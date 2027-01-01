$ErrorActionPreference = 'Stop'

function Close-RoverAppWindows {
    if (-not ('TMAppWindowCloser' -as [type])) {
        Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
public static class TMAppWindowCloser {
    [DllImport("user32.dll", SetLastError = true)]
    public static extern bool PostMessage(IntPtr hWnd, uint message, IntPtr wParam, IntPtr lParam);
}
'@
    }

    Get-Process chrome -ErrorAction SilentlyContinue |
        Where-Object { $_.MainWindowHandle -ne 0 -and $_.MainWindowTitle -like '*Rover*' } |
        ForEach-Object {
            [void][TMAppWindowCloser]::PostMessage($_.MainWindowHandle, 0x0010, [IntPtr]::Zero, [IntPtr]::Zero)
        }
}

$unreadCount = $null
$checkError = $null

try {
    Add-Type -AssemblyName UIAutomationClient
    Add-Type -AssemblyName UIAutomationTypes

    $deadline = [DateTime]::UtcNow.AddSeconds(40)
    $buttonCondition = [System.Windows.Automation.PropertyCondition]::new(
        [System.Windows.Automation.AutomationElement]::ControlTypeProperty,
        [System.Windows.Automation.ControlType]::Button
    )
    $notificationPattern = [regex]'(?i)Notifications Center,\s*(\d+)\s+unread notifications?'

    while ([DateTime]::UtcNow -lt $deadline) {
        $roverWindows = Get-Process chrome -ErrorAction SilentlyContinue |
            Where-Object { $_.MainWindowHandle -ne 0 -and $_.MainWindowTitle -like '*Rover*' }

        foreach ($process in $roverWindows) {
            $window = [System.Windows.Automation.AutomationElement]::FromHandle($process.MainWindowHandle)
            $buttons = $window.FindAll(
                [System.Windows.Automation.TreeScope]::Descendants,
                $buttonCondition
            )
            foreach ($button in $buttons) {
                $match = $notificationPattern.Match($button.Current.Name)
                if ($match.Success) {
                    $unreadCount = [int]$match.Groups[1].Value
                    break
                }
            }
            if ($null -ne $unreadCount) { break }
        }
        if ($null -ne $unreadCount) { break }
        Start-Sleep -Milliseconds 500
    }

} catch {
    $checkError = 'Windows could not read the Rover app notification indicator.'
} finally {
    Close-RoverAppWindows
}

if ($null -ne $unreadCount) {
    Write-Output "ROVER_UNREAD_COUNT=$unreadCount"
    exit 0
}
if ($null -eq $checkError) {
    $checkError = 'Rover opened, but its unread notification count was not available. Sign in to Rover and try again.'
}
Write-Output "ROVER_CHECK_ERROR=$checkError"
exit 2
