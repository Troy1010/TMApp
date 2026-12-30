Option Explicit
Dim shell, fs, root, javaHome, javaw, java, command, result
Set shell = CreateObject("WScript.Shell")
Set fs = CreateObject("Scripting.FileSystemObject")
root = fs.GetParentFolderName(WScript.ScriptFullName)
shell.CurrentDirectory = root
javaHome = shell.ExpandEnvironmentStrings("%JAVA_HOME%")
If Not fs.FileExists(javaHome & "\bin\javaw.exe") Then
    javaHome = "C:\Program Files\Android\Android Studio\jbr"
End If
If fs.FileExists(javaHome & "\bin\javaw.exe") Then
    javaw = Chr(34) & javaHome & "\bin\javaw.exe" & Chr(34)
    shell.Environment("PROCESS")("JAVA_HOME") = javaHome
Else
    javaw = "javaw.exe"
End If
If Not fs.FileExists(root & "\build\install\TMApp\lib\TMApp.jar") Then
    result = shell.Run("cmd.exe /c gradlew.bat installDist", 0, True)
    If result <> 0 Then
        MsgBox "TMApp could not be built. Install JDK 17 and run gradlew.bat installDist for details.", 16, "TMApp"
        WScript.Quit 1
    End If
End If
command = javaw & " -cp " & Chr(34) & root & "\build\install\TMApp\lib\*" & Chr(34) & " tmapp.MainKt"
On Error Resume Next
shell.Run command, 0, False
If Err.Number <> 0 Then
    MsgBox "Java could not be started. Install JDK 17 and set JAVA_HOME.", 16, "TMApp"
End If
