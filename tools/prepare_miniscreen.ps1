param([Parameter(Mandatory)][string]$StagingDirectory)

# Only modify the disposable build's resources. Keep the primary service, package and signing key.
$ErrorActionPreference = 'Stop'
$tree = [IO.Path]::GetFullPath($StagingDirectory)
$build = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\build\'))
if (!$tree.StartsWith($build, [StringComparison]::OrdinalIgnoreCase)) { throw 'Expected a staged build directory' }
$file = Join-Path $tree 'xml/accessibility_service_config.xml'
$xml = [IO.File]::ReadAllText($file)
$old = 'android:canPerformGestures="true"'
if ($xml.Contains('android:canPerformGestures="false"')) { return }
if (!$xml.Contains($old)) { throw 'Unexpected gesture configuration' }
[IO.File]::WriteAllText($file, $xml.Replace($old, 'android:canPerformGestures="false"'), [Text.UTF8Encoding]::new($false))
