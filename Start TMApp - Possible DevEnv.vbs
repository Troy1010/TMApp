Option Explicit
Dim shell, fs, root, javaHome, javaw, command, result, q, jar, log, envFile, envValue, envArgument, envReader
Set shell = CreateObject("WScript.Shell")
Set fs = CreateObject("Scripting.FileSystemObject")
q = Chr(34)
root = fs.GetParentFolderName(WScript.ScriptFullName)
shell.CurrentDirectory = root
envValue = "Normal"
envFile = root & "\settings.devenv.txt"
If fs.FileExists(envFile) Then
    Set envReader = fs.OpenTextFile(envFile, 1, False)
    envValue = Trim(envReader.ReadAll)
    envReader.Close
Else
    Set envReader = fs.CreateTextFile(envFile, True)
    envReader.Write "Normal"
    envReader.Close
End If
envArgument = ""
If envValue = "DevEnv1" Then envArgument = " --dev-env-1"
If envValue = "DevEnv2" Then envArgument = " --dev-env-2"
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
If Not fs.FileExists(jar) Then
    log = shell.ExpandEnvironmentStrings("%TEMP%") & "\TMApp-build.log"
    result = shell.Run("cmd.exe /d /c gradlew.bat installDist > " & q & log & q & " 2>&1", 0, True)
    If result <> 0 Or Not fs.FileExists(jar) Then
        MsgBox "TMApp could not be built. Install JDK 17 and check the build log:" & vbCrLf & log, 16, "TMApp"
        WScript.Quit 1
    End If
End If
command = javaw & " -cp " & q & root & "\build\install\TMApp\lib\*" & q & " tmapp.MainKt" & envArgument
On Error Resume Next
shell.Run command, 0, False
If Err.Number <> 0 Then
    MsgBox "Java could not be started. Install JDK 17 and set JAVA_HOME.", 16, "TMApp"
End If
