Option Explicit
Dim shell, fs, root, javaHome, javaw, command, result, q, jar, log, envFile, envValue, envArgument, envReader, envText, settingLines, envLine, equalsAt, settingName
Set shell = CreateObject("WScript.Shell")
Set fs = CreateObject("Scripting.FileSystemObject")
q = Chr(34)
root = fs.GetParentFolderName(WScript.ScriptFullName)
shell.CurrentDirectory = root
envValue = "Normal"
envFile = root & "\settings.devenv.txt"
If fs.FileExists(envFile) Then
    Set envReader = fs.OpenTextFile(envFile, 1, False)
    envText = envReader.ReadAll
    envReader.Close
    settingLines = Split(Replace(envText, vbCr, ""), vbLf)
    For Each envLine In settingLines
        envLine = Trim(envLine)
        If Len(envLine) > 0 And Left(envLine, 1) <> "#" Then
            equalsAt = InStr(1, envLine, "=", vbBinaryCompare)
            If equalsAt > 0 Then
                settingName = Trim(Left(envLine, equalsAt - 1))
                If LCase(settingName) = "launchmode" Then
                    envValue = Trim(Mid(envLine, equalsAt + 1))
                    If Len(envValue) >= 2 Then
                        If Left(envValue, 1) = """" And Right(envValue, 1) = """" Then
                            envValue = Mid(envValue, 2, Len(envValue) - 2)
                        End If
                    End If
                End If
            End If
        End If
    Next
Else
    Set envReader = fs.CreateTextFile(envFile, True)
    envReader.Write "# Possible launchMode values are listed in DevEnvList.txt." & vbCrLf & "launchMode = ""Normal"""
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
jar = root & "\build\install\TMApp-DevEnv\lib\TMApp-DevEnv.jar"
If Not fs.FileExists(jar) Then
    log = shell.ExpandEnvironmentStrings("%TEMP%") & "\TMApp-build.log"
    result = shell.Run("cmd.exe /d /c gradlew.bat installDevEnvDist > " & q & log & q & " 2>&1", 0, True)
    If result <> 0 Or Not fs.FileExists(jar) Then
        MsgBox "TMApp could not be built. Install JDK 17 and check the build log:" & vbCrLf & log, 16, "TMApp"
        WScript.Quit 1
    End If
End If
command = javaw & " -cp " & q & root & "\build\install\TMApp-DevEnv\lib\*" & q & " tmapp.DevEnvMainKt" & envArgument
On Error Resume Next
shell.Run command, 0, False
If Err.Number <> 0 Then
    MsgBox "Java could not be started. Install JDK 17 and set JAVA_HOME.", 16, "TMApp"
End If
