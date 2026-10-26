param(
  [Parameter(Mandatory = $true)][string]$Folder,
  [Parameter(Mandatory = $true)][string]$UploadUser
)
$ErrorActionPreference = 'Stop'
$repo = 'D:\new\pmcReport\pva-service'
Write-Host "folder=$Folder uploadUser=$UploadUser"
Set-Location $repo
& mvn -q "-Dtest=PpBulkFolderImportOnce" "-Dpp.import.dir=$Folder" "-Dpp.upload.user=$UploadUser" test
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-Host OK
