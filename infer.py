"""TingPu offline CPU inference. Model definitions adapted from ROSVOT (see LICENSE-ROSVOT.txt)."""
import json,math,sys
from pathlib import Path
import numpy as np
import torch
import torch.nn.functional as F
import yaml
from modules.rosvot.rosvot import MidiExtractor,WordbdExtractor
from modules.pe.rmvpe.model import E2E0

ROOT=Path(__file__).resolve().parent/'checkpoints'
torch.set_num_threads(4)
torch.set_num_interop_threads(1)
def load(name,cls):
    folder=ROOT/name
    obj=torch.load(folder/'model.pt',map_location='cpu',weights_only=True)
    if name=='rmvpe':
        model=cls(4,1,(2,2))
        state=obj['model']
    else:
        cfg=yaml.safe_load((folder/'config.yaml').read_text('utf8'))
        cfg.update(word_bd_threshold=.5,note_bd_threshold=.85)
        model=cls(cfg)
        raw=obj['state_dict']
        state=raw['model'] if 'model' in raw else {k[6:]:v for k,v in raw.items() if k.startswith('model.')}
    model.load_state_dict(state,strict=True)
    return model.eval()

def filters(rate,n,bands,htk):
    # Area-normalized triangular filters, HTK for RMVPE and Slaney for ROSVOT.
    s=math.log(6.4)/27
    def mel(f):
        return 2595*math.log10(1+f/700) if htk else (f*.015 if f<1000 else 15+math.log(f/1000)/s)
    m=np.linspace(mel(30),mel(rate/2),bands+2)
    f=700*(10**(m/2595)-1) if htk else np.where(m<15,m/.015,1000*np.exp(s*(m-15)))
    f=f[:,None]
    x=np.linspace(0,rate/2,n//2+1)
    y=np.minimum((x-f[:-2])/(f[1:-1]-f[:-2]),(f[2:]-x)/(f[2:]-f[1:-1]))
    return torch.tensor(y.clip(min=0)*2/(f[2:]-f[:-2]),dtype=torch.float32)

def upsample(y):
    # Polyphase, 16 kHz to 24 kHz.
    t=torch.arange(-24,25,dtype=torch.float64)[None,:]-torch.tensor([[0],[2/3],[4/3]],dtype=torch.float64)
    taps=torch.sinc(t)*torch.sinc(t/24)
    taps=(taps/taps.sum(dim=1,keepdim=True)).float()
    return F.conv1d(F.pad(y[:,None],(24,24),mode='reflect'),taps[:,None],stride=2).transpose(1,2).reshape(1,-1)[:,:math.ceil(y.size(1)*1.5)]

class Extract:
    def __init__(self):
        self.pe=load('rmvpe',E2E0)
        self.rwbd=load('rwbd',WordbdExtractor)
        self.midi=load('rosvot',MidiExtractor)
        self.fbank=filters(16000,1024,128,True)
        self.mbank=filters(24000,512,80,False)

    def pitch(self,y,length):
        spec=torch.stft(F.pad(y,(512,512)),1024,160,window=torch.hann_window(1024),center=False,return_complex=True)
        mel=(self.fbank@spec.abs()).clamp_min(1e-5).log()
        k=mel.shape[-1]
        scores=self.pe(F.pad(mel,(0,-k%32)))[:,:k]
        ids=torch.arange(360)
        weights=scores*((ids-scores.argmax(-1,keepdim=True)).abs()<=4)
        cents=(weights*(ids*20+1997.3794084376191)).sum(-1)/weights.sum(-1).clamp_min(1e-9)
        freq=(10*2**(cents/1200))[0].numpy()
        confidence=scores.amax(-1)[0].numpy()
        freq[confidence<.03]=0
        for i in np.flatnonzero(np.diff(np.r_[False,freq>0,False])).reshape(-1,2):
            if i[1]-i[0]<=6:freq[i[0]:i[1]]=0
        pos=np.arange(length)*128/240
        f0=np.interp(pos,np.arange(k),freq)
        silent=np.interp(pos,np.arange(k),(freq==0).astype(float))>.5
        f0[silent]=0
        z=(np.log1p(f0/700)-math.log1p(50/700))*254/(math.log1p(900/700)-math.log1p(50/700))+1
        self.confidence=np.interp(pos,np.arange(k),confidence)
        return torch.from_numpy(z.clip(1,255).round()).long()[None],torch.from_numpy(silent).long()[None],f0

    @torch.inference_mode()
    def segment(self,audio,cues):
        y=torch.from_numpy(audio)[None]
        z=upsample(y).clamp(-1,1)
        n=math.ceil(z.size(-1)/128)
        z=F.pad(z,(192,192+n*128-z.size(-1)),mode='reflect')
        spec=torch.stft(z,512,128,window=torch.hann_window(512),center=False,return_complex=True)
        mel=(self.mbank@torch.sqrt(spec.abs().square()+1e-9)).clamp_min(1e-5).log10().transpose(1,2)
        p,uv,f0=self.pitch(y,n)
        pad=-n%16
        args=dict(mel=F.pad(mel[:,:,:40],(0,0,0,pad)),pitch=F.pad(p,(0,pad)),uv=F.pad(uv,(0,pad)),
                  non_padding=(torch.arange(n+pad)<n)[None],train=False)
        words=self.rwbd(**args)['word_bd_pred']
        hop=128/24000
        # Keep inferred boundaries outside the region covered by supplied marks.
        manual=[round(t/hop) for t in cues if 0<t<len(audio)/16000]
        for j in manual:
            words[0,max(0,j-21):min(n,j+22)]=0
        for j in manual:
            if 0<j<n-1:words[0,j]=1
        output=self.midi(word_bd=words,**args)
        starts=[0]+output['note_bd_pred'][0,:n].nonzero().flatten().tolist()+[n]
        notes=output['note_pred'][0].tolist()
        result=[]
        for i,(l,r) in enumerate(zip(starts,starts[1:])):
            f=f0[l:r]
            voiced=f[f>0]
            strength=len(voiced)/max(1,len(f))
            midi=notes[i]
            guide=round(69+12*math.log2(np.median(voiced)/440),2) if len(voiced) else 0
            # Preserve the local contour in 4-hop blocks for short vowels,
            # glides and releases. The first six fields stay compatible.
            idx=np.arange(l+1,r,4)
            contour=np.zeros((len(idx),2),dtype=np.int32)
            contour[:,0]=np.where(f0[idx]>0,np.rint(690+120*np.log2(f0[idx].clip(1)/440)),0)
            contour[:,1]=np.rint(100*self.confidence[idx])
            result.append([l*hop,r*hop,midi,int(words[0,l]),round(strength,2),guide,contour.ravel().tolist()])
        return result


def splice(a,b,at):
    # Use the same overlap cut for the contour as for the audio windows.
    step=512/24000
    i=max(0,round((at-a[7])/step))
    j=max(0,round((at-b[7])/step))
    a[6]=a[6][:2*i]+b[6][2*j:]


def join(left,right,at):
    if not left:return right
    # Prefer a boundary both overlapping windows agree on. If the seam lies
    # inside a held vowel, keep one continuous event.
    options=[(abs(a[0]-at)+3*abs(a[0]-b[0]),i,j)
             for i,a in enumerate(left) if abs(a[0]-at)<.84
             for j,b in enumerate(right) if abs(a[0]-b[0])<.065]
    if options:
        _,i,j=min(options)
        out=left[:i]+right[j:]
        if i:out[i-1][1]=out[i][0]
        return out
    l=[x for x in left if x[0]<at]
    r=[x for x in right if x[1]>at]
    if not l or not r:return l+r
    if l[-1][2]==r[0][2] and r[0][0]<at-.09:
        splice(l[-1],r[0],at)
        l[-1][1]=r[0][1]
        return l+r[1:]
    l[-1][1]=r[0][0]=at
    r[0][3]=0
    return l+r

def infer(audio,cues,progress):
    total=len(audio)/16000
    if total<.35 or not np.isfinite(audio).all() or np.max(np.abs(audio))<1e-5:return []
    model=Extract()
    div=max(1,math.ceil(total/12))
    result=[]
    for k in range(div):
        start=round(k*len(audio)/div)
        lo=max(0,start-24000)
        hi=min(len(audio),round((k+1)*len(audio)/div)+24000)
        time=lo/16000
        chunk=model.segment(audio[lo:hi],[t-time for t in cues if time<=t<hi/16000])
        for row in chunk:
            row.append(time+row[0])
            row[0]+=time
            row[1]+=time
        result=join(result,chunk,start/16000)
        progress(round(100*(k+1)/div))
    for row in result:
        # Window joins can move boundaries. Drop samples outside the
        # retained interval, retaining the original 4-hop alignment.
        origin=row.pop()
        step=512/24000
        start=round((row[0]-origin)/step)
        count=round((row[1]-row[0])/step)
        row[6]=row[6][2*max(0,start):2*max(0,start+count)]
        row[0]=round(row[0],4)
        row[1]=round(min(total,row[1]),4)
    return [a for a in result if a[1]>a[0]]

if __name__=='__main__':
    stream=sys.stdin.buffer
    cues=json.loads(stream.readline(1048576))
    if not isinstance(cues,list) or len(cues)>30000 or any(type(t) not in (int,float) or not math.isfinite(t) for t in cues):
        raise ValueError('invalid timestamps')
    pcm=np.frombuffer(stream.read(),dtype='<i2').astype(np.float32)/32768
    notes=infer(pcm,cues,lambda p:print('%'+str(p),flush=True))
    print(json.dumps(notes,allow_nan=False,separators=(',',':')),flush=True)

