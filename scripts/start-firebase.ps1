param([string] $ToolchainDirectory)

$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
try {
    $tools = if ($ToolchainDirectory) { (Resolve-Path -LiteralPath $ToolchainDirectory).Path } else { Join-Path $PWD '.local' }
    $localJdk = Get-ChildItem -LiteralPath $tools -Directory -Filter 'jdk-25*' -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
    if ($localJdk) { $env:JAVA_HOME = $localJdk.FullName }
    if ($env:JAVA_HOME) { $env:PATH = "$env:JAVA_HOME\bin;$env:PATH" }

    $env:npm_config_cache = Join-Path $PWD '.local\npm-cache'
    $env:FIREBASE_EMULATORS_PATH = Join-Path $PWD '.local\firebase-emulators'
    $env:XDG_CONFIG_HOME = Join-Path $PWD '.local\firebase-config'
    $cachedEmulators = Join-Path $tools 'firebase-emulators'
    if (Test-Path -LiteralPath $cachedEmulators) { $env:FIREBASE_EMULATORS_PATH = $cachedEmulators }
    $cli = Join-Path $tools 'firebase\node_modules\.bin\firebase.cmd'
    if (!(Test-Path -LiteralPath $cli)) {
        npm.cmd install --prefix .local/firebase --no-audit --no-fund --save-exact firebase-tools@16.0.0
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
        $cli = '.local\firebase\node_modules\.bin\firebase.cmd'
    }

    $data = '.local/firebase-data'
    $options = @('--project', 'demo-milky-rhythm', '--only', 'auth,firestore', "--export-on-exit=$data")
    if (Test-Path -LiteralPath "$data/firebase-export-metadata.json") {
        $options += "--import=$data"
    }

    & $cli emulators:start @options
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
