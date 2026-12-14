$proj = $PSScriptRoot

$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
if (-not $sdk) { $sdk = "$env:LOCALAPPDATA\Android\Sdk" }
if (-not (Test-Path $sdk)) { throw "Android SDK not found; set ANDROID_HOME" }

$btRoot = Join-Path $sdk 'build-tools'
$btDir = Get-ChildItem $btRoot -Directory -ErrorAction SilentlyContinue |
    Sort-Object { try { [version]$_.Name } catch { [version]'0.0.0' } } -Descending |
    Select-Object -First 1
if (-not $btDir) { throw "no build-tools found under $btRoot" }
$bt = $btDir.FullName

$platRoot = Join-Path $sdk 'platforms'
$plat34 = Join-Path $platRoot 'android-34'
if (Test-Path $plat34) {
    $platform = $plat34
} else {
    $platform = (Get-ChildItem $platRoot -Directory -Filter 'android-*' |
        Sort-Object { [int]($_.Name -replace 'android-', '') } -Descending |
        Select-Object -First 1).FullName
}
$androidJar = Join-Path $platform 'android.jar'
if (-not (Test-Path $androidJar)) { throw "android.jar not found: $androidJar" }

if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) {
    $jdks = @()
    foreach ($root in @("$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Java")) {
        if (Test-Path $root) {
            $jdks += Get-ChildItem $root -Directory -Filter 'jdk-17*' -ErrorAction SilentlyContinue
        }
    }
    $studioJbr = "$env:ProgramFiles\Android\Android Studio\jbr"
    if (Test-Path $studioJbr) { $jdks += Get-Item $studioJbr }
    $picked = $jdks | Sort-Object Name -Descending | Select-Object -First 1
    if ($picked) { $env:JAVA_HOME = $picked.FullName }
}
if (-not $env:JAVA_HOME) { throw "JAVA_HOME is not set and no JDK 17 was found" }
$javac = Join-Path $env:JAVA_HOME 'bin\javac.exe'
if (-not (Test-Path $javac)) { throw "javac not found under $env:JAVA_HOME" }

$release = Join-Path (Split-Path $proj -Parent) "release\MainScreenSwitch.apk"
$libs = Join-Path $proj 'libs'
$depJars = @(
    "$libs\api\classes.jar", "$libs\aidl\classes.jar", "$libs\provider\classes.jar",
    "$libs\shared\classes.jar", "$libs\annotation.jar", "$libs\kotlin-stdlib.jar")
$cp = "$androidJar;" + ($depJars -join ";")

if ($env:MS_KEYSTORE) {
    if (-not (Test-Path $env:MS_KEYSTORE)) { throw "missing keystore: $env:MS_KEYSTORE" }
    if (-not $env:MS_KSPASS) { throw "MS_KSPASS is not set" }
    $ksPath = $env:MS_KEYSTORE
    $keyAlias = if ($env:MS_KEYALIAS) { $env:MS_KEYALIAS } else { 'mainscreen' }
    $ksPassArg = 'env:MS_KSPASS'
    $keyPassArg = if ($env:MS_KEYPASS) { 'env:MS_KEYPASS' } else { 'env:MS_KSPASS' }
} else {
    $ksPath = "$env:USERPROFILE\.android\debug.keystore"
    if (-not (Test-Path $ksPath)) { throw "missing debug keystore: $ksPath" }
    $keyAlias = 'androiddebugkey'
    $ksPassArg = 'pass:android'
    $keyPassArg = 'pass:android'
}

foreach ($tool in @("$bt\d8.bat", "$bt\aapt2.exe", "$bt\zipalign.exe", "$bt\apksigner.bat")) {
    if (-not (Test-Path $tool)) { throw "missing build tool: $tool" }
}
Remove-Item "$proj\out\dex\classes.dex" -ErrorAction SilentlyContinue
New-Item -ItemType Directory "$proj\out\dex" -Force | Out-Null

& $javac -encoding UTF-8 -cp $cp -d "$proj\out\classes" (Get-ChildItem "$proj\src\io\github\aaxianyu\mainscreenswitch\*.java").FullName
if ($LASTEXITCODE -ne 0) { throw "javac failed" }
$d8Inputs = @((Get-ChildItem -Recurse "$proj\out\classes" -Filter *.class).FullName) + $depJars
& "$bt\d8.bat" --release --lib $androidJar --output "$proj\out\dex" $d8Inputs
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

# Screen-standby helper: compile standalone dex and pack as assets/screenstandby.dex
$standbyDir = Join-Path $proj 'standby'
$standbySources = @(Get-ChildItem $standbyDir -Filter *.java -ErrorAction SilentlyContinue).FullName
if ($standbySources.Count -eq 0) { throw "standby source not found under $standbyDir" }
$standbyOut = Join-Path $proj 'out\standby'
Remove-Item $standbyOut -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory "$standbyOut\classes" -Force | Out-Null
New-Item -ItemType Directory "$standbyOut\dex" -Force | Out-Null
& $javac -encoding UTF-8 -cp $androidJar -d "$standbyOut\classes" $standbySources
if ($LASTEXITCODE -ne 0) { throw "standby javac failed" }
& "$bt\d8.bat" --release --lib $androidJar --output "$standbyOut\dex" (Get-ChildItem -Recurse "$standbyOut\classes" -Filter *.class).FullName
if ($LASTEXITCODE -ne 0) { throw "standby d8 failed" }

Remove-Item "$proj\out\app-unsigned.apk", "$proj\out\app-aligned.apk", $release -ErrorAction SilentlyContinue
& "$bt\aapt2.exe" compile --dir "$proj\res" -o "$proj\out\compiled.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }
& "$bt\aapt2.exe" link -o "$proj\out\app-unsigned.apk" -I $androidJar --manifest "$proj\AndroidManifest.xml" --min-sdk-version 31 --target-sdk-version 34 "$proj\out\compiled.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }
python -c "import zipfile; z=zipfile.ZipFile(r'$proj\out\app-unsigned.apk','a',zipfile.ZIP_DEFLATED); z.write(r'$proj\out\dex\classes.dex','classes.dex'); z.write(r'$proj\out\standby\dex\classes.dex','assets/screenstandby.dex'); z.close(); print('dex added')"
if ($LASTEXITCODE -ne 0) { throw "dex injection failed" }
& "$bt\zipalign.exe" -f -p 4 "$proj\out\app-unsigned.apk" "$proj\out\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }
& "$bt\apksigner.bat" sign --ks $ksPath --ks-key-alias $keyAlias --ks-pass $ksPassArg --key-pass $keyPassArg --out $release "$proj\out\app-aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "sign failed" }
Write-Output "BUILD OK $release"
