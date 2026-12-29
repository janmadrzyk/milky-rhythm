param(
    [string] $ToolchainDirectory,
    [switch] $Headless
)

$ErrorActionPreference = 'Stop'

function Invoke-AdbProbe {
    # Windows PowerShell can turn ADB's stderr into a terminating error under Stop.
    # A missing emulator or one that is still starting is expected during these probes.
    $ErrorActionPreference = 'Continue'
    $PSNativeCommandUseErrorActionPreference = $false
    $result = & $adb @args 2>$null
    if ($LASTEXITCODE -eq 0) { $result }
}

Push-Location (Join-Path $PSScriptRoot '..')
try {
    if ($ToolchainDirectory) {
        $tools = (Resolve-Path -LiteralPath $ToolchainDirectory).Path
        $env:ANDROID_HOME = Join-Path $tools 'android'
        $env:GRADLE_USER_HOME = Join-Path $tools 'gradle'
        $jdk = Get-ChildItem -LiteralPath $tools -Directory -Filter 'jdk-25*' |
            Sort-Object Name -Descending | Select-Object -First 1
        if ($jdk) { $env:JAVA_HOME = $jdk.FullName }
    }
    if (!$env:ANDROID_HOME -or !$env:JAVA_HOME) {
        throw 'Set ANDROID_HOME and JAVA_HOME or pass -ToolchainDirectory for an existing local setup.'
    }
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
    $env:ANDROID_USER_HOME = (New-Item -ItemType Directory -Force .local/android-user).FullName
    $env:ANDROID_EMULATOR_HOME = $env:ANDROID_USER_HOME
    $env:ANDROID_AVD_HOME = (New-Item -ItemType Directory -Force .local/avd).FullName

    $emulator = Join-Path $env:ANDROID_HOME 'emulator\emulator.exe'
    $adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
    $avdManager = Get-ChildItem -LiteralPath (Join-Path $env:ANDROID_HOME 'cmdline-tools') -Filter avdmanager.bat -Recurse |
        Select-Object -First 1 -ExpandProperty FullName
    if (!$avdManager) { throw 'Android SDK Command-line Tools are required to create the demo devices.' }

    if (!(Test-Path -LiteralPath 'app/src/main/res/raw/who_wfa_boys_2006_v1.csv') -or
        !(Test-Path -LiteralPath 'app/src/main/res/raw/who_wfa_girls_2006_v1.csv')) {
        & (Join-Path $PSScriptRoot 'import-who-weight-for-age.ps1')
    }

    & .\gradlew.bat :app:assembleDebug
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $devices = [ordered]@{ '5570' = 'MilkyRhythm_A'; '5572' = 'MilkyRhythm_B' }
    $available = & $emulator -list-avds
    foreach ($port in $devices.Keys) {
        $name = $devices[$port]
        $serial = "emulator-$port"
        $running = Invoke-AdbProbe -s $serial emu avd name
        if ($running) {
            if ($name -notin $running) { throw "Port $port already belongs to another device." }
            continue
        }
        if ($name -notin $available) {
            'no' | & $avdManager create avd --name $name --package 'system-images;android-37.0;default;x86_64' --device pixel_8
            if ($LASTEXITCODE -ne 0) { throw "Could not create $name. Check the API 37.0 system image in SDK Manager." }
            $avdConfig = Join-Path $env:ANDROID_AVD_HOME "$name.avd\config.ini"
            $configText = [IO.File]::ReadAllText($avdConfig)
            if ($configText -match '(?m)^hw\.keyboard\s*=') {
                $configText = $configText -replace '(?m)^hw\.keyboard[ \t]*=[^\r\n]*', 'hw.keyboard=yes'
            } else {
                $configText = $configText.TrimEnd() + "`r`nhw.keyboard=yes`r`n"
            }
            [IO.File]::WriteAllText($avdConfig, $configText)
        }
        $arguments = "-avd $name -port $port -no-snapshot -no-audio -no-metrics -gpu swiftshader_indirect -cores 2 -memory 2048"
        if ($Headless) {
            Start-Process -FilePath $emulator -ArgumentList "$arguments -no-window" -WindowStyle Hidden
        } else {
            Start-Process -FilePath $emulator -ArgumentList $arguments -WindowStyle Normal
        }
    }

    foreach ($port in $devices.Keys) {
        $serial = "emulator-$port"
        $deadline = (Get-Date).AddMinutes(4)
        do {
            $boot = Invoke-AdbProbe -s $serial shell getprop sys.boot_completed
            if ($boot -eq '1') { break }
            if ((Get-Date) -ge $deadline) { throw "The Android emulator $serial didn't finish starting." }
            Start-Sleep -Seconds 2
        } while ($true)

        & $adb -s $serial install -r .\app\build\outputs\apk\debug\app-debug.apk
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
        & $adb -s $serial shell am start -n dev.milkyrhythm.journal/dev.milkyrhythm.journal.MainActivity
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
} finally {
    Pop-Location
}
