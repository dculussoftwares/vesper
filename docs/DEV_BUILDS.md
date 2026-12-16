# Dev builds on real phones

Every push to `main` that can change the APKs (not only docs, design or web) builds **Vesper Dev** (`com.dculus.vesper.dev`) and **Kids Dev** (`com.dculus.vesper.kids.dev`)
and uploads them to Firebase App Distribution (`.github/workflows/dev-distribute.yml`). They install beside the Play
apps, so nothing is uninstalled. They are debug builds: not minified, debug App Check provider, no anonymous statistics
upload. Check release behaviour (R8, Play Integrity) with an `rc` tag ([RELEASING.md](RELEASING.md)).

## One-time setup (a maintainer)

1. **Signing key**, only for Dev builds; its fingerprints are in `infra/gcp/terraform.tfvars`:

   ```bash
   keytool -genkeypair -keystore vesper-dev.jks -storetype PKCS12 -alias dev \
     -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Vesper Dev"
   keytool -list -v -keystore vesper-dev.jks -alias dev   # SHA-1 and SHA-256
   ```

   A new key (or a fork) must replace the `app-dev` and `kids-dev` fingerprints in `infra/gcp/terraform.tfvars`
   through a PR, or Google sign-in and the Dev API keys refuse the build. After merging, wait for the `infra` workflow to
   succeed, then run `dev-distribute` by hand: the run started by the merge may have read the old Firebase config.

2. **Secrets** of the GitHub environment `dev` (created by `infra/github`):

   | Secret | What |
   |---|---|
   | `DEV_KEYSTORE_BASE64` | `base64 -i vesper-dev.jks` |
   | `DEV_KEYSTORE_PASSWORD` | the keystore password |
   | `DEV_TESTERS` | tester emails, comma-separated (kept out of this public repo) |

3. If the first upload says the app was not found, open Firebase Console > App Distribution and press **Get started**
   for each Dev app (Terraform has no resource for it).

## Per phone

1. Accept the invitation email, then install from it. Allow installs from the browser or the App Tester app.
2. Turn off Vesper's blocking permissions in the Play app, so two blockers don't run at once.
3. **App Check token** (linking and sync fail without it). Open the Dev app once with USB or wireless debugging on:

   ```bash
   adb logcat -d -s DebugAppCheckProvider
   ```

   Add the token to the repository secret `APP_CHECK_DEV_DEBUG_TOKENS`, then run the `infra` workflow. A GitHub secret
   can't be read back, so keep the whole JSON somewhere safe:

   ```json
   { "app-dev": { "phone1": "<token>" }, "kids-dev": { "phone2": "<token>" } }
   ```

   The token survives updates. Uninstalling or clearing the app's data makes a new one.

## Updates

Opening a Dev app offers a newer build (sign in once with the tester account); App Tester and the email work too.
Android asks to confirm each install.

## Build one locally

```bash
./gradlew :app:installDebug :kids:installDebug -Pvesper.dev=true                        # first install
./gradlew :app:installDebug :kids:installDebug -Pvesper.dev=true -Pvesper.dev.code=42   # over installed build 42
```

The build number is the `N` in the installed version `0.1.0-dev.N`: Android refuses a lower one (the default is 1), and
a higher one would block the next CI builds.

Set `VESPER_DEV_KEYSTORE_FILE` and `VESPER_DEV_KEYSTORE_PASSWORD` to sign with the Dev key, or a local build can't
replace a CI one. It needs the Dev `google-services.json` (`DEV=1 scripts/ci/fetch-google-services.sh`, then fetch the
normal one again afterwards).
