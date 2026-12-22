# Android release signing

The Android CI workflow can produce either an unsigned release bundle or a signed
Android App Bundle (AAB). Google Play requires a signed AAB.

## Configure the upload key

1. Generate and securely back up an upload keystore on a trusted machine:

   ```bash
   keytool -genkeypair -v -keystore tapchat-upload.jks -keyalg RSA -keysize 2048 -validity 10000 -alias tapchat-upload
   ```

   Keep the keystore and passwords private. Do not commit the keystore to Git.

2. Base64-encode the keystore as a single line.

   Linux:
   ```bash
   base64 -w 0 tapchat-upload.jks
   ```

   macOS:
   ```bash
   base64 -i tapchat-upload.jks | tr -d '\n'
   ```

   PowerShell:
   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("tapchat-upload.jks"))
   ```

3. In GitHub, open **Settings → Secrets and variables → Actions** and add all
   four repository secrets:

   - `ANDROID_KEYSTORE_BASE64`: the one-line Base64 output
   - `ANDROID_KEYSTORE_PASSWORD`: keystore password
   - `ANDROID_KEY_ALIAS`: alias used when creating the key
   - `ANDROID_KEY_PASSWORD`: private-key password

4. Re-run the Android CI workflow. It restores the keystore into the runner's
   temporary directory, configures the Gradle release signing config, and verifies
   the AAB signature before uploading the artifact.

The workflow rejects partially configured signing secrets. If all four are absent,
it deliberately produces an unsigned AAB and emits a warning. Never upload that
unsigned bundle to Google Play.

Back up the keystore and passwords independently. Losing the upload key can
complicate future app updates; do not regenerate it for an app already enrolled
in Play App Signing without following Google's key-reset process.
