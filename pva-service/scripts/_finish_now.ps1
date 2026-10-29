$ErrorActionPreference = "Stop"
$key = Join-Path $env:USERPROFILE ".ssh\id_ed25519"
$target = "l@10.162.122.141"
$bin = Join-Path $env:TEMP "pp-template-plain.bin"
$sh = Join-Path $PSScriptRoot "_remote_fix_tpl.sh"
$extract = Join-Path $PSScriptRoot "extract_pp_template_plain.py"

if (-not (Test-Path $bin)) {
    & python $extract $bin
    if ($LASTEXITCODE -ne 0) { throw "extract failed" }
}

Write-Host "scp bin..."
& scp -i $key -o BatchMode=yes $bin "${target}:/home/l/local/budget/data/pp-bundled/PP_ProdDemandPlan_template.bin"
if ($LASTEXITCODE -ne 0) { throw "scp bin failed" }

Write-Host "scp fix sh..."
& scp -i $key -o BatchMode=yes $sh "${target}:/tmp/_remote_fix_tpl.sh"
if ($LASTEXITCODE -ne 0) { throw "scp sh failed" }

Write-Host "run fix..."
& ssh -i $key -o BatchMode=yes $target "bash /tmp/_remote_fix_tpl.sh"
if ($LASTEXITCODE -ne 0) { throw "remote fix failed" }

Write-Host "verify export API..."
python (Join-Path $PSScriptRoot "_verify_export.py")
