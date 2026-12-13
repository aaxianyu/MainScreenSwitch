$sdk = "$env:LOCALAPPDATA\Android\Sdk"
$bt = "$sdk\build-tools\35.0.0"
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.18.8-hotspot"
$proj = $PSScriptRoot
$release = Join-Path (Split-Path $proj -Parent) "release\MainScreenSwitch.apk"
$shizukuJars = @("$proj\libs\api\classes.jar", "$proj\libs\aidl\classes.jar", "$proj\libs\provider\classes.jar", "$proj\libs\shared\classes.jar", "$proj\libs\annotation.jar", "$proj\libs\kotlin-stdlib.jar")
$cp = "$sdk\platforms\android-34\android.jar;" + ($shizukuJars -join ";")
foreach ($tool in @("$bt\d8.bat", "$bt\aapt2.exe", "$bt\zipalign.exe", "$bt\apksigner.bat")) {
    if (-not (Test-Path $tool)) { throw "missing build tool: $tool" }
}
javac -encoding UTF-8 -cp $cp -d "$proj\out\classes" (Get-ChildItem "$proj\src\io\github\aaxianyu\mainscreenswitch\*.java").FullName
if ($LASTEXITCODE -ne 0) { throw "javac failed" }
$d8Inputs = @((Get-ChildItem -Recurse "$proj\out\classes" -Filter *.class).FullName) + $shizukuJars
& "$bt\d8.bat" --release --lib "$sdk\platforms\android-34\android.jar" --output "$proj\out\dex" $d8Inputs
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }
Remove-Item "$proj\out\app-unsigned.apk", "$proj\out\app-aligned.apk", $release -ErrorAction SilentlyContinue
& "$bt\aapt2.exe" compile --dir "$proj\res" -o "$proj\out\compiled.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }
& "$bt\aapt2.exe" link -o "$proj\out\app-unsigned.apk" -I "$sdk\platforms\android-34\android.jar" --manifest "$proj\AndroidManifest.xml" --min-sdk-version 31 --target-sdk-version 34 "$proj\out\compiled.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }
python -c "import zipfile; z=zipfile.ZipFile(r'$proj\out\app-unsigned.apk','a',zipfile.ZIP_DEFLATED); z.write(r'$proj\out\dex\classes.dex','classes.dex'); z.close(); print('dex added')"
if ($LASTEXITCODE -ne 0) { throw "dex injection failed" }
& "$bt\zipalign.exe" -f -p 4 "$proj\out\app-unsigned.apk" "$proj\out\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }
& "$bt\apksigner.bat" sign --ks "$env:USERPROFILE\.android\debug.keystore" --ks-pass pass:android --key-pass pass:android --out $release "$proj\out\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "sign failed" }
Write-Output "BUILD OK $release"
