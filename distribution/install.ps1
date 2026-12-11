# Installs Tscript (Windows, PowerShell 5.1 or newer):
#
#     irm <url of this script> | iex
#     & ([scriptblock]::Create((irm <url of this script>))) -NoModifyPath
#
# It downloads the release archive (with a Java runtime, nothing else is needed), installs it
# into %USERPROFILE%\.tscript and adds its bin folder to the user's PATH, so that 'tscript' is a
# command in new terminals. Installing again updates Tscript; installed packages
# (.tscript\packages) and the storage of save/load are kept.
#
# Parameters (or environment variables):
#     -Version <tag>      a release, e.g. v1.2.0 (TSCRIPT_VERSION; default: the latest)
#     -Directory <dir>    where to install (TSCRIPT_HOME; default: %USERPROFILE%\.tscript)
#     -Archive <file>     install a downloaded archive instead of downloading one
#     -NoModifyPath       do not change the PATH
#     -Uninstall          remove Tscript (installed packages and the storage are kept)
# TSCRIPT_DOWNLOAD_URL: where the releases are (default: the GitHub releases of Tscript).

param(
    [string]$Version = $(if ($env:TSCRIPT_VERSION) { $env:TSCRIPT_VERSION } else { 'latest' }),
    [string]$Directory = $(if ($env:TSCRIPT_HOME) { $env:TSCRIPT_HOME } else { Join-Path $env:USERPROFILE '.tscript' }),
    [string]$Archive = '',
    [switch]$NoModifyPath,
    [switch]$Uninstall
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version 2.0

$DownloadUrl = if ($env:TSCRIPT_DOWNLOAD_URL) { $env:TSCRIPT_DOWNLOAD_URL } else { 'https://github.com/Leko1705/Tscript/releases' }

# 'throw', not 'exit': with 'irm ... | iex' exit would close the user's PowerShell window
function Fail([string]$Message) {
    throw "tscript install: $Message"
}

$HomeDirectory = [System.IO.Path]::GetFullPath($Directory).TrimEnd('\')
$Bin = Join-Path $HomeDirectory 'bin'

# The installation replaces bin\, runtime\ and lib\ of the directory: never do that in the
# user's folder itself, a drive root, or a directory that is used for something else.
function Test-HomeDirectory {
    $userProfile = [System.IO.Path]::GetFullPath($env:USERPROFILE).TrimEnd('\')
    if ($HomeDirectory -eq $userProfile -or [System.IO.Path]::GetPathRoot($HomeDirectory).TrimEnd('\') -eq $HomeDirectory) {
        Fail "refusing to install into ${HomeDirectory}: choose a directory of its own, e.g. $userProfile\.tscript"
    }
    if ((Test-Path (Join-Path $HomeDirectory 'bin')) -and -not (Test-Path (Join-Path $HomeDirectory 'runtime\tscript.jar'))) {
        Fail "$HomeDirectory has a bin folder but is no Tscript installation: choose another directory with -Directory"
    }
}

# ------------------------------------------------------------------ PATH

# The user's PATH in the registry, unexpanded (e.g. %USERPROFILE%\bin stays as it is).
function Get-UserPath {
    $key = [Microsoft.Win32.Registry]::CurrentUser.OpenSubKey('Environment')
    try {
        if ($null -eq $key) { return '' }
        return [string]$key.GetValue('Path', '', [Microsoft.Win32.RegistryValueOptions]::DoNotExpandEnvironmentNames)
    }
    finally {
        if ($null -ne $key) { $key.Close() }
    }
}

function Set-UserPath([string]$Value) {
    $key = [Microsoft.Win32.Registry]::CurrentUser.CreateSubKey('Environment')
    try {
        $key.SetValue('Path', $Value, [Microsoft.Win32.RegistryValueKind]::ExpandString)
    }
    finally {
        $key.Close()
    }
    # tell running programs (e.g. Explorer, so that new terminals see it) that the PATH changed
    if (-not ('Tscript.Environment' -as [type])) {
        Add-Type -Namespace Tscript -Name Environment -MemberDefinition @'
[DllImport("user32.dll", SetLastError = true, CharSet = CharSet.Auto)]
public static extern IntPtr SendMessageTimeout(IntPtr hWnd, uint Msg, UIntPtr wParam, string lParam,
    uint fuFlags, uint uTimeout, out UIntPtr lpdwResult);
'@
    }
    $result = [UIntPtr]::Zero
    [void][Tscript.Environment]::SendMessageTimeout([IntPtr]0xffff, 0x1A, [UIntPtr]::Zero, 'Environment', 2, 5000, [ref]$result)
}

function Split-PathList([string]$Value) {
    return @($Value -split ';' | Where-Object { $_ -ne '' })
}

function Test-SamePath([string]$A, [string]$B) {
    return [Environment]::ExpandEnvironmentVariables($A).TrimEnd('\') -ieq $B.TrimEnd('\')
}

function Add-ToUserPath {
    $entries = Split-PathList (Get-UserPath)
    foreach ($entry in $entries) {
        if (Test-SamePath $entry $Bin) { return $false }
    }
    Set-UserPath ((@($Bin) + $entries) -join ';')
    return $true
}

function Remove-FromUserPath {
    $entries = Split-PathList (Get-UserPath)
    $kept = @($entries | Where-Object { -not (Test-SamePath $_ $Bin) })
    if ($kept.Count -eq $entries.Count) { return $false }
    Set-UserPath ($kept -join ';')
    return $true
}

# ------------------------------------------------------------------ uninstall

if ($Uninstall) {
    Test-HomeDirectory
    if (-not (Test-Path (Join-Path $HomeDirectory 'runtime\tscript.jar'))) { Fail "no Tscript installation in $HomeDirectory" }
    if (Remove-FromUserPath) { Write-Host "removed $Bin from the PATH" }
    foreach ($part in 'bin', 'runtime', 'lib', 'VERSION') {
        $path = Join-Path $HomeDirectory $part
        if (Test-Path $path) { Remove-Item -Recurse -Force $path }
    }
    Write-Host "removed Tscript from $HomeDirectory"
    $rest = @(Get-ChildItem -Force $HomeDirectory)
    if ($rest.Count -gt 0) {
        Write-Host "kept: $(($rest | ForEach-Object { $_.Name }) -join ' ') (remove $HomeDirectory to delete them too)"
    }
    else {
        Remove-Item $HomeDirectory
    }
    return
}

# ------------------------------------------------------------------ download

Test-HomeDirectory

$temporary = Join-Path ([System.IO.Path]::GetTempPath()) ("tscript-" + [Guid]::NewGuid())
New-Item -ItemType Directory -Path $temporary | Out-Null
try {
    if (-not $Archive) {
        # x64 archive; Windows on ARM runs it emulated
        $asset = 'tscript-windows-x64.zip'
        $url = if ($Version -eq 'latest') { "$DownloadUrl/latest/download/$asset" } else { "$DownloadUrl/download/$Version/$asset" }
        Write-Host "downloading $url"
        [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
        $Archive = Join-Path $temporary $asset
        $previousProgress = $ProgressPreference
        $ProgressPreference = 'SilentlyContinue' # the progress bar makes Invoke-WebRequest very slow
        try {
            try { Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $Archive }
            catch { Fail "can not download ${url}: $($_.Exception.Message)" }
            try { Invoke-WebRequest -UseBasicParsing -Uri "$url.sha256" -OutFile "$Archive.sha256" }
            catch { Fail "can not download the checksum ${url}.sha256: $($_.Exception.Message)" }
        }
        finally {
            $ProgressPreference = $previousProgress
        }
        $expected = ((Get-Content -Raw "$Archive.sha256").Trim() -split '\s+')[0]
        $actual = (Get-FileHash -Algorithm SHA256 $Archive).Hash
        if ($expected -ine $actual) { Fail 'the download is damaged (checksum mismatch), please try again' }
    }
    if (-not (Test-Path $Archive)) { Fail "no such archive: $Archive" }

    # -------------------------------------------------------------- install

    $extracted = Join-Path $temporary 'extracted'
    Expand-Archive -Path $Archive -DestinationPath $extracted -Force
    $new = Join-Path $extracted 'tscript'
    if (-not (Test-Path (Join-Path $new 'runtime\tscript.jar')) -or -not (Test-Path (Join-Path $new 'bin\tscript.bat'))) {
        Fail "$Archive is no Tscript archive"
    }

    New-Item -ItemType Directory -Force -Path $HomeDirectory | Out-Null
    foreach ($part in 'bin', 'runtime', 'lib') {
        $target = Join-Path $HomeDirectory $part
        if (Test-Path $target) { Remove-Item -Recurse -Force $target }
        Move-Item (Join-Path $new $part) $target
    }
    Copy-Item (Join-Path $new 'VERSION') (Join-Path $HomeDirectory 'VERSION') -Force
    New-Item -ItemType Directory -Force -Path (Join-Path $HomeDirectory 'packages') | Out-Null
}
finally {
    Remove-Item -Recurse -Force $temporary -ErrorAction SilentlyContinue
}

$installed = & (Join-Path $Bin 'tscript.bat') --version 2>$null
if ($LASTEXITCODE -ne 0) { Fail "the installed runtime does not start: $Bin\tscript.bat --version" }
Write-Host "installed $installed into $HomeDirectory"

if ($NoModifyPath) {
    Write-Host "Add $Bin to your PATH to use 'tscript'."
}
else {
    if (Add-ToUserPath) { Write-Host "added $Bin to your PATH" }
    if (-not ((Split-PathList $env:Path) | Where-Object { Test-SamePath $_ $Bin })) { $env:Path = "$Bin;$env:Path" }
    Write-Host "'tscript' is ready (open a new terminal if it is not found)."
}
