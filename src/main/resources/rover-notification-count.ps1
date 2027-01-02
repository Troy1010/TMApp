$ErrorActionPreference = 'Stop'

Add-Type -AssemblyName UIAutomationClient
Add-Type -AssemblyName UIAutomationTypes
Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing

$overlayReferences = @(
    [System.Windows.Forms.Form].Assembly.Location,
    [System.Drawing.Bitmap].Assembly.Location
)
Add-Type -ReferencedAssemblies $overlayReferences -TypeDefinition @'
using System;
using System.Drawing;
using System.Runtime.InteropServices;
using System.Windows.Forms;

public static class RoverWindowNative {
    [StructLayout(LayoutKind.Sequential)]
    public struct RECT { public int Left, Top, Right, Bottom; }

    [DllImport("user32.dll", SetLastError = true)]
    public static extern bool GetWindowRect(IntPtr hwnd, out RECT rect);

    [DllImport("user32.dll", SetLastError = true)]
    public static extern bool PostMessage(IntPtr hwnd, uint message, IntPtr wParam, IntPtr lParam);
}

public sealed class RoverCheckingOverlay : Form {
    private readonly Timer animationTimer;
    private int angle;

    public RoverCheckingOverlay(Rectangle bounds) {
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.Manual;
        Bounds = bounds;
        ShowInTaskbar = false;
        TopMost = true;
        BackColor = Color.FromArgb(26, 31, 29);
        Opacity = 0.84;
        DoubleBuffered = true;
        animationTimer = new Timer { Interval = 75 };
        animationTimer.Tick += (s, e) => { angle = (angle + 24) % 360; Invalidate(); };
        animationTimer.Start();
    }

    protected override void OnPaint(PaintEventArgs e) {
        base.OnPaint(e);
        var g = e.Graphics;
        g.SmoothingMode = System.Drawing.Drawing2D.SmoothingMode.AntiAlias;
        int cx = ClientSize.Width / 2;
        int cy = ClientSize.Height / 2 - 12;
        const int radius = 18;
        for (int i = 0; i < 12; i++) {
            int a = (angle + i * 30) % 360;
            double radians = a * Math.PI / 180.0;
            int x1 = cx + (int)(Math.Cos(radians) * (radius - 6));
            int y1 = cy + (int)(Math.Sin(radians) * (radius - 6));
            int x2 = cx + (int)(Math.Cos(radians) * radius);
            int y2 = cy + (int)(Math.Sin(radians) * radius);
            int alpha = 40 + (int)(215.0 * ((i + 1) / 12.0));
            using (var pen = new Pen(Color.FromArgb(alpha, 211, 218, 214), 3)) {
                pen.StartCap = System.Drawing.Drawing2D.LineCap.Round;
                pen.EndCap = System.Drawing.Drawing2D.LineCap.Round;
                g.DrawLine(pen, x1, y1, x2, y2);
            }
        }
        using (var font = new Font("Segoe UI", 15f, FontStyle.Regular, GraphicsUnit.Point))
        using (var brush = new SolidBrush(Color.FromArgb(245, 238, 242, 239)))
        using (var format = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center }) {
            g.DrawString("Checking Rover..", font, brush,
                new RectangleF(0, cy + 30, ClientSize.Width, 34), format);
        }
    }

    protected override void Dispose(bool disposing) {
        if (disposing) animationTimer.Dispose();
        base.Dispose(disposing);
    }
}
'@

$overlay = $null
$roverHandle = [IntPtr]::Zero
$unreadCount = $null
$checkError = $null

try {
    $deadline = [DateTime]::UtcNow.AddSeconds(40)
    $buttonCondition = [System.Windows.Automation.PropertyCondition]::new(
        [System.Windows.Automation.AutomationElement]::ControlTypeProperty,
        [System.Windows.Automation.ControlType]::Button
    )
    $notificationPattern = '(?i)Notifications Center,\s*(\d+)\s+unread notifications?'

    while ([DateTime]::UtcNow -lt $deadline -and $null -eq $unreadCount) {
        $roverProcess = Get-Process chrome -ErrorAction SilentlyContinue |
            Where-Object { $_.MainWindowHandle -ne 0 -and $_.MainWindowTitle -like '*Rover*' } |
            Select-Object -First 1

        if ($null -ne $roverProcess) {
            $candidateHandle = [IntPtr]$roverProcess.MainWindowHandle
            if ($candidateHandle -ne $roverHandle) {
                if ($null -ne $overlay) { $overlay.Close(); $overlay.Dispose() }
                $roverHandle = $candidateHandle
                $rect = [RoverWindowNative+RECT]::new()
                if ([RoverWindowNative]::GetWindowRect($roverHandle, [ref]$rect)) {
                    $bounds = [Drawing.Rectangle]::FromLTRB($rect.Left, $rect.Top, $rect.Right, $rect.Bottom)
                    if ($bounds.Width -gt 0 -and $bounds.Height -gt 0) {
                        $overlay = [RoverCheckingOverlay]::new($bounds)
                        $overlay.Show()
                        [System.Windows.Forms.Application]::DoEvents()
                    }
                }
            }

            try {
                $root = [System.Windows.Automation.AutomationElement]::FromHandle($roverHandle)
                if ($null -ne $root) {
                    $buttons = $root.FindAll([System.Windows.Automation.TreeScope]::Descendants, $buttonCondition)
                    foreach ($button in $buttons) {
                        $match = [regex]::Match($button.Current.Name, $notificationPattern)
                        if ($match.Success) {
                            $unreadCount = [int]$match.Groups[1].Value
                            break
                        }
                    }
                }
            } catch {
                # Rover may still be loading its accessibility tree; retry until timeout.
            }
        }

        if ($null -eq $unreadCount) {
            if ($null -ne $overlay) { [System.Windows.Forms.Application]::DoEvents() }
            Start-Sleep -Milliseconds 300
        }
    }
} catch {
    $checkError = $_.Exception.Message
} finally {
    if ($roverHandle -ne [IntPtr]::Zero) {
        [void][RoverWindowNative]::PostMessage($roverHandle, 0x0010, [IntPtr]::Zero, [IntPtr]::Zero)
        Start-Sleep -Milliseconds 250
    }
    if ($null -ne $overlay) {
        $overlay.Close()
        $overlay.Dispose()
    }
}

if ($null -ne $unreadCount) {
    "ROVER_UNREAD_COUNT=$unreadCount"
} else {
    if ([string]::IsNullOrWhiteSpace($checkError)) {
        $checkError = 'Rover unread notification count was not available. Sign in to Rover and try again.'
    }
    "ROVER_CHECK_ERROR=$checkError"
}
