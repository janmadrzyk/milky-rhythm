[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$root = Join-Path $PSScriptRoot '..'
$cache = Join-Path $root '.local'
$output = Join-Path $root 'app/src/main/res/raw'
New-Item -ItemType Directory -Force $cache, $output | Out-Null
$baseUrl = 'https://cdn.who.int/media/docs/default-source/child-growth/child-growth-standards/indicators/weight-for-age/expanded-tables'
$tables = @{
    girls = '5BDFD79DE222D0F660C1662ADC02995E879374F5B3260571A357A2EC771DA629'
    boys = 'C4E251201C6CD352FBDD7797A7A298AFF8C78B7525BD242FEDEC4494F3CCB095'
}

function Read-WorkbookXml($Zip, [string] $Path) {
    $reader = [IO.StreamReader]::new($Zip.GetEntry($Path).Open())
    try { [xml] $reader.ReadToEnd() } finally { $reader.Dispose() }
}

foreach ($table in $tables.GetEnumerator()) {
    $group = $table.Key
    $workbook = Join-Path $cache "wfa-$group.xlsx"
    if (!(Test-Path -LiteralPath $workbook)) {
        Invoke-WebRequest -UseBasicParsing "$baseUrl/wfa-$group-percentiles-expanded-tables.xlsx" -OutFile $workbook
    }
    if ((Get-FileHash -LiteralPath $workbook -Algorithm SHA256).Hash -ne $table.Value) {
        throw "The $group workbook does not match the pinned WHO table. Check or remove $workbook."
    }

    $zip = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $workbook).Path)
    try {
        $strings = (Read-WorkbookXml $zip 'xl/sharedStrings.xml').DocumentElement.si
        $rows = (Read-WorkbookXml $zip 'xl/worksheets/sheet1.xml').DocumentElement.sheetData.row
        $header = $rows[0].c | Select-Object -First 4 | ForEach-Object { $strings[[int] $_.v].t }
        if (($header -join ',') -ne 'Age,L,M,S' -or $rows.Count -ne 1858) {
            throw "Unexpected layout for the WHO $group table."
        }

        $culture = [Globalization.CultureInfo]::InvariantCulture
        $lines = @('day,l,m,s') + @(for ($day = 0; $day -le 1856; $day++) {
            $cells = $rows[$day + 1].c
            if ([int] $cells[0].v -ne $day) { throw "Missing row for day $day." }
            $parameters = $cells[1..3] | ForEach-Object {
                [double]::Parse($_.v, $culture).ToString('G15', $culture)
            }
            "$day," + ($parameters -join ',')
        })
    } finally {
        $zip.Dispose()
    }

    $csv = Join-Path $output "who_wfa_${group}_2006_v1.csv"
    [IO.File]::WriteAllText($csv, ($lines -join "`n") + "`n", [Text.UTF8Encoding]::new($false))
    Write-Output "WHO $group ready (1857 days)"
}
