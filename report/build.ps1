param([string]$OutputDirectory = 'build')

$ErrorActionPreference = 'Stop'
$previousTexInputs = $env:TEXINPUTS
Push-Location $PSScriptRoot
try {
    foreach ($tool in 'pdflatex', 'bibtex') {
        if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) {
            throw "Required TeX tool is missing: $tool"
        }
    }
    $destination = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot $OutputDirectory))
    New-Item -ItemType Directory -Force -Path $destination | Out-Null
    # Prefer this build's auxiliary files over stale main.toc/main.aux beside main.tex.
    $env:TEXINPUTS = "$destination;$previousTexInputs"

    function Invoke-PdfPass([int]$Pass) {
        $transcript = Join-Path $destination "pdflatex-pass-$Pass.txt"
        & pdflatex -interaction=nonstopmode -halt-on-error -file-line-error "-output-directory=$destination" main.tex *> $transcript
        if ($LASTEXITCODE -ne 0) {
            Get-Content -LiteralPath $transcript -Tail 30
            throw "PDF pass $Pass failed; see $transcript"
        }
    }

    Invoke-PdfPass 1
    & bibtex (Join-Path $destination 'main') *> (Join-Path $destination 'bibtex-output.txt')
    if ($LASTEXITCODE -ne 0) { throw 'BibTeX failed; see bibtex-output.txt in the output directory.' }
    Invoke-PdfPass 2
    Invoke-PdfPass 3

    $log = Get-Content -LiteralPath (Join-Path $destination 'main.log') -Raw
    if ($log -match 'undefined references|undefined citations|multiply defined|Rerun to get cross-references right|Rerun to get outlines right|Table widths have changed') {
        throw 'References or table widths are not stable; inspect main.log before publishing.'
    }
    Write-Output (Join-Path $destination 'main.pdf')
} finally {
    $env:TEXINPUTS = $previousTexInputs
    Pop-Location
}
