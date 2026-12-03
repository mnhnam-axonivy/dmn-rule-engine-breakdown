<#
.SYNOPSIS
  Builds the DMN Rule Engine extension of this repository and installs it into VS Code.

.DESCRIPTION
  1. pnpm install --frozen-lockfile        (skip with -SkipInstall)
  2. pnpm run build                         (pnpm run build:production with -Production)
  1-2 run in rule-engine-vscode, the pnpm workspace of the extension.
  3. vsce package into .tools\vsix, with the version of rule-engine-vscode/extension/package.json like the CI
  4. code --install-extension <vsix> --force

  Needs the Node.js of "engines" in rule-engine-vscode/package.json (24.11+) and pnpm 12.20.0.
  If the Node.js on the PATH is older, a portable Node.js is downloaded into .tools and checked against the
  SHASUMS256.txt of nodejs.org; pnpm is installed into .tools as well. Nothing is installed on the system.
  The extension needs the Axon Ivy Designer (extensionDependencies of extension/package.json): install it first.
  Afterwards run "Developer: Reload Window" in VS Code to start the new build.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\build-and-install.ps1

.EXAMPLE
  .\build-and-install.ps1 -SkipInstall

.EXAMPLE
  .\build-and-install.ps1 -Production -Code code-insiders
#>
[CmdletBinding()]
param(
  # skip "pnpm install", e.g. when no dependency changed since the last run
  [switch]$SkipInstall,
  # minified build like a release
  [switch]$Production,
  # command line of the VS Code to install into, e.g. code-insiders
  [string]$Code = 'code'
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

# downloaded when the Node.js on the PATH is too old
$PortableNodeVersion = '24.22.3'
$PnpmVersion = '12.20.0'

$repoRoot = $PSScriptRoot
# the pnpm workspace of the extension and its page
$workspaceDir = Join-Path $repoRoot 'rule-engine-vscode'
$extensionDir = Join-Path $workspaceDir 'extension'
$tools = Join-Path $repoRoot '.tools'
$vsce = Join-Path $extensionDir 'node_modules\.bin\vsce.cmd'

function Invoke-Step {
  param([string]$Title, [scriptblock]$Command)
  Write-Host ''
  Write-Host "==> $Title" -ForegroundColor Cyan
  # tools write warnings to stderr, which Windows PowerShell turns into errors once the output is redirected:
  # judge a tool by its exit code only. Out-Host keeps its output out of the return value of the caller.
  $ErrorActionPreference = 'Continue'
  $global:LASTEXITCODE = 0
  & $Command | Out-Host
  if ($LASTEXITCODE -ne 0) {
    throw "$Title failed with exit code $LASTEXITCODE"
  }
}

function Get-RequiredNodeVersion {
  # "engines" of the workspace's package.json, e.g. ">=24.11"
  $engines = (Get-Content (Join-Path $workspaceDir 'package.json') -Raw -Encoding UTF8 | ConvertFrom-Json).engines.node
  $parts = @(($engines -replace '[^0-9.]', '').Split('.') | Where-Object { $_ }) + @('0', '0')
  return [version]($parts[0..2] -join '.')
}

function Install-PortableNode {
  $name = "node-v$PortableNodeVersion-win-x64"
  $directory = Join-Path $tools $name
  if (Test-Path (Join-Path $directory 'node.exe')) {
    return $directory
  }
  New-Item -ItemType Directory -Force $tools | Out-Null
  [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
  $base = "https://nodejs.org/dist/v$PortableNodeVersion"
  $zip = Join-Path $tools "$name.zip"
  Write-Host "Downloading Node.js $PortableNodeVersion into $tools ..."
  Invoke-WebRequest "$base/$name.zip" -OutFile $zip -UseBasicParsing
  $checksums = (Invoke-WebRequest "$base/SHASUMS256.txt" -UseBasicParsing).Content
  $expected = $checksums -split "`n" | Where-Object { $_.Trim().EndsWith("  $name.zip") } | Select-Object -First 1
  $actual = (Get-FileHash $zip -Algorithm SHA256).Hash
  if (-not $expected -or $actual -ne $expected.Split(' ')[0].ToUpperInvariant()) {
    Remove-Item $zip
    throw "The checksum of $name.zip does not match the SHASUMS256.txt of nodejs.org."
  }
  Expand-Archive $zip -DestinationPath $tools -Force
  Remove-Item $zip
  return $directory
}

function Resolve-NodeDirectory {
  param([version]$Minimum)
  $node = Get-Command node -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($node) {
    $version = [version]((& $node.Source -v).Trim().TrimStart('v'))
    if ($version -lt $Minimum) {
      Write-Host "Node.js $version on the PATH is older than $Minimum."
    } elseif (-not (Test-Path (Join-Path (Split-Path $node.Source) 'npm.cmd'))) {
      # e.g. a shim of nvm, volta or scoop: its npm is elsewhere
      Write-Host "Node.js $version on the PATH has no npm.cmd next to it."
    } else {
      return Split-Path $node.Source
    }
  }
  return Install-PortableNode
}

function Resolve-Pnpm {
  param([string]$NodeDirectory, [string]$Version)
  $prefix = Join-Path $tools "pnpm-$Version"
  if (-not (Test-Path (Join-Path $prefix 'node_modules\pnpm\bin\pnpm.mjs'))) {
    $npm = Join-Path $NodeDirectory 'npm.cmd'
    Invoke-Step "Install pnpm $Version into $prefix" {
      & $npm install --no-audit --no-fund --ignore-scripts --prefix $prefix "pnpm@$Version"
    }
  }
  # installed without its scripts, pnpm cannot start through the pnpm.cmd of npm: this one starts it with Node.js
  $bin = Join-Path $tools 'bin'
  New-Item -ItemType Directory -Force $bin | Out-Null
  $pnpm = Join-Path $bin 'pnpm.cmd'
  Set-Content $pnpm "@node `"%~dp0..\pnpm-$Version\node_modules\pnpm\bin\pnpm.mjs`" %*" -Encoding Ascii
  return $pnpm
}

function Wait-CompleteZip {
  param([string]$Path, [int]$TimeoutSeconds = 120)
  # vsce reports the package as done while it may still be writing the file: a zip is complete once it opens,
  # its directory is written last
  Add-Type -AssemblyName System.IO.Compression.FileSystem
  $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
  while ((Get-Date) -lt $deadline) {
    try {
      [IO.Compression.ZipFile]::OpenRead($Path).Dispose()
      return
    } catch {
      Start-Sleep -Milliseconds 500
    }
  }
  throw "$Path is not a complete zip file after $TimeoutSeconds seconds."
}

function Get-InstalledExtensions {
  # the command line of VS Code writes deprecation warnings to stderr
  $ErrorActionPreference = 'Continue'
  return @(& $codeCommand --list-extensions --show-versions 2>$null)
}

function Resolve-Code {
  $command = Get-Command $Code -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($command) {
    return $command.Source
  }
  $default = Join-Path $env:LOCALAPPDATA 'Programs\Microsoft VS Code\bin\code.cmd'
  if ($Code -eq 'code' -and (Test-Path $default)) {
    return $default
  }
  throw "'$Code' is not on the PATH. In VS Code run 'Shell Command: Install code command in PATH', or pass -Code."
}

$codeCommand = Resolve-Code
$nodeDirectory = Resolve-NodeDirectory (Get-RequiredNodeVersion)
$pnpm = Resolve-Pnpm $nodeDirectory $PnpmVersion
# the build starts "node" and "pnpm" by name: these come first
$env:PATH = "$nodeDirectory;$(Split-Path $pnpm);$env:PATH"
Write-Host "Node.js $(& (Join-Path $nodeDirectory 'node.exe') -v), pnpm $(& $pnpm -v)"

Push-Location $workspaceDir
try {
  if (-not $SkipInstall) {
    Invoke-Step 'pnpm install' { & $pnpm install --frozen-lockfile }
  }

  $buildScript = if ($Production) { 'build:production' } else { 'build' }
  Invoke-Step "pnpm run $buildScript" { & $pnpm run $buildScript }

  $package = Get-Content (Join-Path $extensionDir 'package.json') -Raw -Encoding UTF8 | ConvertFrom-Json
  $version = $package.version
  $vsixDir = Join-Path $tools 'vsix'
  New-Item -ItemType Directory -Force $vsixDir | Out-Null
  Get-ChildItem $vsixDir -Filter "$($package.name)-*.vsix" | Remove-Item
  $vsix = Join-Path $vsixDir "$($package.name)-$version.vsix"

  Push-Location $extensionDir
  try {
    Invoke-Step "vsce package $version" {
      & $vsce package --no-dependencies --skip-license --out $vsix
    }
  } finally {
    Pop-Location
  }
  Wait-CompleteZip $vsix

  $installed = Get-InstalledExtensions | ForEach-Object { ($_ -split '@')[0] }
  foreach ($dependency in @($package.extensionDependencies)) {
    if ($installed -notcontains $dependency) {
      Write-Host "$dependency is not installed in VS Code: VS Code looks for it in the Marketplace." -ForegroundColor Yellow
    }
  }

  # --force: every build has the version of extension/package.json
  try {
    Invoke-Step "Install $(Split-Path $vsix -Leaf) into VS Code" { & $codeCommand --install-extension $vsix --force }
  } catch {
    # on Windows the install can fail with EPERM on renaming its folder while VS Code still completes it
    if ((Get-InstalledExtensions) -notcontains "$($package.publisher).$($package.name)@$version") {
      throw
    }
    Write-Host 'VS Code reported an error, but the extension is installed.' -ForegroundColor Yellow
  }

  Write-Host ''
  Write-Host "Installed $($package.name) $version from $vsix" -ForegroundColor Green
  Write-Host 'Run "Developer: Reload Window" in VS Code to start it.'
} finally {
  Pop-Location
}
