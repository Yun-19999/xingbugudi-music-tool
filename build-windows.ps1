$ErrorActionPreference='Stop'
Push-Location $PSScriptRoot
try {
 New-Item -ItemType Directory -Force dist | Out-Null
 $csc="$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
 & $csc /nologo /platform:x64 /target:winexe /r:System.Web.Extensions.dll '/out:dist\听谱-转谱测试版.exe' '/resource:scoreOnly.html,page' ScoreOnly.cs
 if($LASTEXITCODE -ne 0){throw 'Windows build failed'}
} finally {Pop-Location}
