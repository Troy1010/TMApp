$ErrorActionPreference = 'Stop'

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
                    Write-Output "ROVER_UNREAD_COUNT=$($match.Groups[1].Value)"
                    exit 0
                }
            }
        }
        Start-Sleep -Milliseconds 500
    }

    Write-Output 'ROVER_CHECK_ERROR=Rover opened, but its unread notification count was not available. Sign in to Rover and try again.'
    exit 2
} catch {
    Write-Output 'ROVER_CHECK_ERROR=Windows could not read the Rover app notification indicator.'
    exit 3
}
