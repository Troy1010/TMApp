Option Explicit
Dim shell, fs, root, javaHome, log, result, q
Set shell = CreateObject("WScript.Shell")
Set fs = CreateObject("Scripting.FileSystemObject")
q = Chr(34)
root = fs.GetParentFolderName(WScript.ScriptFullName)
shell.CurrentDirectory = root
javaHome = shell.ExpandEnvironmentStrings("%JAVA_HOME%")
If Not fs.FileExists(javaHome & "\bin\javac.exe") Then
    javaHome = "C:\Program Files\Android\Android Studio\jbr"
End If
If Not fs.FileExists(javaHome & "\bin\javac.exe") Then
    MsgBox "Install JDK 17 and set JAVA_HOME before rebuilding TMApp.", 16, "TMApp"
    WScript.Quit 1
End If
shell.Environment("PROCESS")("JAVA_HOME") = javaHome
log = shell.ExpandEnvironmentStrings("%TEMP%") & "\TMApp-build.log"
result = shell.Run("cmd.exe /d /c gradlew.bat installDist installDevEnvDist > " & q & log & q & " 2>&1", 0, True)
If result = 0 Then
    MsgBox "Both TMApp builds were rebuilt. Use Launch TMApp - Production for normal mode, or Launch TMApp - Development for the DevEnv build.", 64, "TMApp"
Else
    MsgBox "The rebuild failed. Check the build log:" & vbCrLf & log, 16, "TMApp"
End If
