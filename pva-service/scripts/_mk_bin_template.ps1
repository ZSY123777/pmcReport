$ErrorActionPreference = "Stop"
$here = $PSScriptRoot
$bin = Join-Path (Split-Path $here -Parent) "src\main\resources\excel\PP_ProdDemandPlan_template.bin"
& python (Join-Path $here "extract_pp_template_plain.py") $bin
if ($LASTEXITCODE -ne 0) { throw "extract failed" }
& python -c "from pathlib import Path; p=Path(r'$bin'); print(p.resolve()); print(p.stat().st_size); print(list(p.read_bytes()[:4]))"
