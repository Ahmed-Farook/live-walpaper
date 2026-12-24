# Java's packager makes a program that doesn't say which Windows versions it knows, and Windows then treats it as
# one from before Windows 8, which can't draw behind the desktop icons. This adds it. Usage: manifest.ps1 <Uphill.exe>
param([string]$program)
$ErrorActionPreference = "Stop"
Add-Type -Namespace Win -Name Resources -MemberDefinition @'
[DllImport("kernel32", SetLastError = true, CharSet = CharSet.Unicode)] public static extern IntPtr LoadLibraryEx(string file, IntPtr zero, uint flags);
[DllImport("kernel32", SetLastError = true)] public static extern IntPtr FindResource(IntPtr module, IntPtr name, IntPtr type);
[DllImport("kernel32", SetLastError = true)] public static extern IntPtr LoadResource(IntPtr module, IntPtr resource);
[DllImport("kernel32", SetLastError = true)] public static extern IntPtr LockResource(IntPtr data);
[DllImport("kernel32", SetLastError = true)] public static extern uint SizeofResource(IntPtr module, IntPtr resource);
[DllImport("kernel32", SetLastError = true)] public static extern bool FreeLibrary(IntPtr module);
[DllImport("kernel32", SetLastError = true, CharSet = CharSet.Unicode)] public static extern IntPtr BeginUpdateResource(string file, bool delete);
[DllImport("kernel32", SetLastError = true)] public static extern bool UpdateResource(IntPtr update, IntPtr type, IntPtr name, ushort language, byte[] data, uint size);
[DllImport("kernel32", SetLastError = true)] public static extern bool EndUpdateResource(IntPtr update, bool discard);
'@
function Assert-Done($good, $what) { if (-not $good) { throw "$what failed: $([Runtime.InteropServices.Marshal]::GetLastWin32Error())" } }
function Read-Manifest {
  $module = [Win.Resources]::LoadLibraryEx($program, [IntPtr]::Zero, 2) # as data
  Assert-Done ($module -ne [IntPtr]::Zero) "Opening"
  try {
    $found = [Win.Resources]::FindResource($module, [IntPtr]1, [IntPtr]24)
    if ($found -eq [IntPtr]::Zero) { return "" }
    $bytes = New-Object byte[] ([Win.Resources]::SizeofResource($module, $found))
    [Runtime.InteropServices.Marshal]::Copy([Win.Resources]::LockResource([Win.Resources]::LoadResource($module, $found)), $bytes, 0, $bytes.Length)
    [Text.Encoding]::UTF8.GetString($bytes).TrimStart([char]0xFEFF)
  } finally { [Win.Resources]::FreeLibrary($module) | Out-Null }
}
$old = Read-Manifest
Write-Host "Manifest before: $old"
if ($old -match "supportedOS") { exit 0 }
$known = '<compatibility xmlns="urn:schemas-microsoft-com:compatibility.v1"><application>' +
  '<supportedOS Id="{4a2f28e3-53b9-4441-ba9c-d69d4a4a6e38}"/><supportedOS Id="{1f676c76-80e1-4239-95bb-83d0f6d0da78}"/>' +
  '<supportedOS Id="{8e0f7a12-bfb3-4fe8-b9a5-48fd50a15a9a}"/></application></compatibility></assembly>'
if (-not $old) { $old = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><assembly xmlns="urn:schemas-microsoft-com:asm.v1" manifestVersion="1.0"></assembly>' }
if ($old -notmatch "</assembly>") { throw "Unknown manifest" }
$new = [Text.Encoding]::UTF8.GetBytes($old.Replace("</assembly>", $known))
Set-ItemProperty $program IsReadOnly $false
$update = [Win.Resources]::BeginUpdateResource($program, $false)
Assert-Done ($update -ne [IntPtr]::Zero) "Starting"
Assert-Done ([Win.Resources]::UpdateResource($update, [IntPtr]24, [IntPtr]1, 1033, $new, $new.Length)) "Changing"
Assert-Done ([Win.Resources]::EndUpdateResource($update, $false)) "Writing"
if ((Read-Manifest) -notmatch "supportedOS") { throw "The manifest did not change" }
Write-Host "Added the Windows versions it knows."
