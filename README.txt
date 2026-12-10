BUILD THE APK (Windows PowerShell, needs git + gh CLI, already logged in with: gh auth login)

1. Unzip this folder, then:
     cd music-tts
     git init -b main
     git add .
     git commit -m "music tts app"
     gh repo create music-tts --private --source=. --push

2. Wait for the build (about 3-5 minutes):
     gh run watch

3. Download the APK:
     gh run download -n app-debug-apk

4. Copy app-debug.apk to your phone and install it
   (allow "Install unknown apps" when asked).

Or in the browser: GitHub repo > Actions > latest run > Artifacts > app-debug-apk.
