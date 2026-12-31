Option Explicit
Dim shell, fs, root, javaHome, javaw, command, result, q, jar, log, userEnvironment, apiKey
Set shell = CreateObject("WScript.Shell")
Set fs = CreateObject("Scripting.FileSystemObject")
q = Chr(34)
root = fs.GetParentFolderName(WScript.ScriptFullName)
shell.CurrentDirectory = root
Set userEnvironment = shell.Environment("USER")
apiKey = userEnvironment("OPENAI_API_KEY")
If Len(apiKey) > 0 Then
    shell.Environment("PROCESS")("OPENAI_API_KEY") = apiKey
End If
javaHome = shell.ExpandEnvironmentStrings("%JAVA_HOME%")
If Not fs.FileExists(javaHome & "\bin\javac.exe") Then
    javaHome = "C:\Program Files\Android\Android Studio\jbr"
End If
If fs.FileExists(javaHome & "\bin\javaw.exe") Then
    javaw = q & javaHome & "\bin\javaw.exe" & q
    shell.Environment("PROCESS")("JAVA_HOME") = javaHome
Else
    javaw = "javaw.exe"
End If
jar = root & "\build\install\TMApp\lib\TMApp.jar"
' Build only on a fresh checkout or after the build directory was removed.
If Not fs.FileExists(jar) Then
    log = shell.ExpandEnvironmentStrings("%TEMP%") & "\TMApp-build.log"
    result = shell.Run("cmd.exe /d /c gradlew.bat installDist > " & q & log & q & " 2>&1", 0, True)
    If result <> 0 Or Not fs.FileExists(jar) Then
        MsgBox "TMApp could not be built. Install JDK 17 and check the build log:" & vbCrLf & log, 16, "TMApp"
        WScript.Quit 1
    End If
End If
command = javaw & " -cp " & q & root & "\build\install\TMApp\lib\*" & q & " tmapp.MainKt"
On Error Resume Next
shell.Run command, 0, False
If Err.Number <> 0 Then
    MsgBox "Java could not be started. Install JDK 17 and set JAVA_HOME.", 16, "TMApp"
End If
