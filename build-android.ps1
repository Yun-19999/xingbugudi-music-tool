$ErrorActionPreference="Stop"
Push-Location $PSScriptRoot
try {
if(!$env:JAVA_HOME){$env:JAVA_HOME="C:\Program Files\Java\jdk-17"}
$env:Path="$env:JAVA_HOME\bin;$env:Path"
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$env:LOCALAPPDATA\Android\Sdk"}
$bt="$sdk\build-tools\36.0.0"
$jar="$sdk\platforms\android-36\android.jar"
function Assert-Stage([string]$step){if($LASTEXITCODE -ne 0){throw $step}}
python -X utf8 assets.py
Assert-Stage 'assets'
New-Item -ItemType Directory -Force 'dist','build\res\drawable','build\res\values','build\res\xml' | Out-Null
Copy-Item ic_note.xml build\res\drawable
Copy-Item purpose.xml build\res\values
Copy-Item play.xml build\res\xml
Set-Location build
New-Item -ItemType Directory -Force classes,dex | Out-Null
& "$bt\aapt2.exe" compile --dir res -o res.zip
Assert-Stage 'compile resources'
& "$bt\aapt2.exe" link -o raw.apk -I $jar --manifest ..\AndroidManifest.xml -A assets res.zip
Assert-Stage 'link'
& "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -classpath $jar -d classes (Get-ChildItem ..\*.java).FullName
Assert-Stage 'javac'
& "$env:JAVA_HOME\bin\jar.exe" cf phone.jar -C classes .
Assert-Stage 'jar'
& "$bt\d8.bat" --release --min-api 26 --lib "$jar" --output dex phone.jar
Assert-Stage 'dex'
python -c "import zipfile; z=zipfile.ZipFile('raw.apk','a'); z.write('dex/classes.dex','classes.dex',zipfile.ZIP_DEFLATED); z.close()"
Assert-Stage 'dex pack'
& "$bt\zipalign.exe" -f 4 raw.apk aligned.apk
Assert-Stage 'align'
$vault=if($env:TINGPU_SIGN_DIR){$env:TINGPU_SIGN_DIR}else{"$env:USERPROFILE\.android\tingpu-local-build"}
New-Item -ItemType Directory -Force $vault | Out-Null
$ks="$vault\mobile.p12"
$pass="$vault\mobile.dpapi"
if(!(Test-Path $pass)){
 if(Test-Path $ks){throw 'Missing local signing credentials'}
 $data=New-Object byte[] 28
 $rng=[Security.Cryptography.RandomNumberGenerator]::Create()
 $rng.GetBytes($data)
 ConvertTo-SecureString ([Convert]::ToBase64String($data)) -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -Encoding ascii $pass
}
$secret=Get-Content $pass | ConvertTo-SecureString
$env:TPK=(New-Object System.Management.Automation.PSCredential('sign',$secret)).GetNetworkCredential().Password
try{
 if(!(Test-Path $ks)){
  & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -keystore $ks -alias tingpu -storetype PKCS12 -storepass:env TPK -keypass:env TPK -keyalg RSA -keysize 3072 -validity 12000 -dname "CN=TingPu Android"
  Assert-Stage 'keytool'
 }
 & "$bt\apksigner.bat" sign --ks $ks --ks-key-alias tingpu --ks-pass env:TPK --out signed.apk aligned.apk
 Assert-Stage 'sign'
}finally{Remove-Item Env:TPK}
& "$bt\apksigner.bat" verify --verbose signed.apk
Assert-Stage 'verify'
& "$bt\zipalign.exe" -c 4 signed.apk
Assert-Stage 'check alignment'
Copy-Item signed.apk "..\dist\TingPu-Android-2.0.0.apk"
} finally {Pop-Location}
