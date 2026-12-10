param(
  [Parameter(Mandatory = $true)]
  [string]$Bundle,
  [Parameter(Mandatory = $true)]
  [ValidateSet('x64', 'arm64')]
  [string]$Arch
)

$ErrorActionPreference = 'Stop'
$media = switch ($Arch) {
  'x64' {
    @{
      Name = 'x86_64'
      Mpv = '91cfd823e7e73afeeb9e6720890b1e86c83c48007accdbd911d478d67bcb8b99'
      Ffmpeg = 'b3c1336e06206d8e91ea243f122dd7cecbd3130c2773255e201d5a39aed93b39'
    }
  }
  'arm64' {
    @{
      Name = 'aarch64'
      Mpv = '406571ba5fae7fd48459466d6e7887afe6b831febd86be8e70f77124f7384103'
      Ffmpeg = '47b1fb7a46e8c6a05f512114665c10a39d4c25800a5e8087af27550bbccbc483'
    }
  }
}
$sevenZip = (Get-Command 7z -ErrorAction SilentlyContinue).Source
if (-not $sevenZip) { $sevenZip = 'C:\Program Files\7-Zip\7z.exe' }
if (-not (Test-Path -LiteralPath $sevenZip -PathType Leaf)) {
  throw '7-Zip is required to unpack mpv and FFmpeg.'
}
$bundlePath = (Resolve-Path -LiteralPath $Bundle).Path
$tools = Join-Path $bundlePath 'tools'
$licenses = Join-Path $bundlePath 'licenses'
New-Item -ItemType Directory -Force -Path $tools, $licenses | Out-Null
# Unmodified copies of the zhongfly/mpv-winbuild 2026-12-10-afd386480c archives. Upstream
# deletes old releases, so the build reads them from a release in this repository.
# The repository is private, so the assets are fetched through the API with a token.
if (-not $env:GH_TOKEN) { throw 'GH_TOKEN is required to download mpv and FFmpeg.' }
$headers = @{ Authorization = "Bearer $env:GH_TOKEN"; 'X-GitHub-Api-Version' = '2022-11-28' }
$release = Invoke-RestMethod -Headers $headers -Uri 'https://api.github.com/repos/hanaretamae/Kaede-Gallery/releases/tags/windows-media-2026-12-10'
$downloads = @(
  @{ Name = "mpv-$($media.Name)-20261210-git-afd386480c.7z"; Sha = $media.Mpv; Exe = 'mpv.exe' },
  @{ Name = "ffmpeg-$($media.Name)-git-3166f4523.7z"; Sha = $media.Ffmpeg; Exe = 'ffmpeg.exe' }
)
foreach ($item in $downloads) {
  $archive = Join-Path $env:RUNNER_TEMP $item.Name
  $asset = @($release.assets | Where-Object { $_.name -eq $item.Name })
  if ($asset.Count -ne 1) { throw "Release asset $($item.Name) is missing." }
  Invoke-WebRequest -Headers ($headers + @{ Accept = 'application/octet-stream' }) -Uri $asset[0].url -OutFile $archive
  $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath $archive).Hash.ToLowerInvariant()
  if ($actual -ne $item.Sha) { throw "Checksum mismatch for $($item.Name)" }
  & $sevenZip x -y "-o$tools" $archive $item.Exe | Out-Null
  if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath (Join-Path $tools $item.Exe))) {
    throw "Could not unpack $($item.Name)"
  }
}

$source = Join-Path $PSScriptRoot '../kotlin/shared-assets/licenses'
Copy-Item -Path (Join-Path $source '*') -Destination $licenses -Recurse -Force
foreach ($name in 'Apache-2.0.txt', 'LGPL-2.1.txt', 'GPL-3.0.txt',
                  'RUST-DEPENDENCY-LICENSES.txt') {
  if (-not (Test-Path -LiteralPath (Join-Path $licenses $name) -PathType Leaf)) {
    throw "License notice $name is missing from the Windows distribution."
  }
}
