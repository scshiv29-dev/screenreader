# GitHub APK releases and Obtainium

Repository: **https://github.com/scshiv29-dev/screenreader**

## Publish the source

Commit the public source files, including `.github/workflows/`, `scripts/`, `config/`,
and the Gradle wrapper JAR. The `.gitignore` excludes local fixtures, signing files,
SDK/tooling directories, generated outputs, and machine-specific configuration.

Before publishing:

```powershell
python scripts/audit_repository.py
python -m unittest discover -s scripts -p "test_*.py" -v
.\gradlew.bat --no-daemon :app:testDebugUnitTest :app:lintDebug
```

For this initially empty repository, the first source publication can be made with:

```powershell
git init
git add .
git status --short
python scripts/audit_repository.py
git commit -m "Initial Reader release"
git branch -M main
git remote add origin https://github.com/scshiv29-dev/screenreader.git
git push -u origin main
```

If your GitHub credential asks for workflow permission when uploading `.github/workflows`,
refresh it with `gh auth refresh -h github.com -s workflow` and finish GitHub's sign-in prompt.

The public-source checker rejects tracked private documents, APKs, archives, signing
files, and generated/local configuration. Private fixture contents are never added
to the public repository or release APK.

## Signing identity

The workflow uses the **same signing identity as the installed Reader APK**.
The public fingerprint is pinned in `config/signing-certificate.sha256`:

```text
3e9b6d7f2eb89699a18c0f9459c8ecc50947c3606a8157770ba159d6cff24bb2
```

Four GitHub repository secrets supply the key to a temporary runner file:

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

These secrets have been configured for the repository. The helper verifies the
local key's fingerprint before uploading them again:

```powershell
.\scripts\Set-GitHubSigningSecrets.ps1 -Repository scshiv29-dev/screenreader
```

Its defaults match this machine's existing Android signing identity. For a different
local path, pass `-KeystorePath` and `-KeyAlias`; passwords can be supplied using
`READER_KEYSTORE_PASSWORD` / `READER_KEY_PASSWORD` environment variables.

Only the certificate fingerprint is public. The keystore and passwords are stored
in GitHub secrets, not in source or release assets. CI fails if signing secrets are
missing or the resulting APK certificate differs from the pinned identity.

## Publish an APK

After the source/workflows are on the default branch, push a stable version tag:

```powershell
git tag v0.2.0
git push origin v0.2.0
```

Alternatively, open **Actions → Signed Android release → Run workflow**, enter a
version such as `0.2.0`, and run it on the desired source revision.

The workflow validates the version, audits public files, runs unit tests and lint,
builds a signed non-debuggable API 36 APK, verifies signing and alignment, and creates
an immutable GitHub Release containing:

- `Reader-android16.apk` — one universal APK for Obtainium to select.
- `Reader-android16.apk.sha256` — content digest.
- `obtainium.json` — update configuration.
- `release.json` — package/version/digest metadata.

Use a new version for each release. Existing release assets are not silently replaced.
Version codes use `major × 1,000,000 + minor × 1,000 + patch`, so `0.2.0` becomes `2000`
and updates the earlier local build. Minor/patch values must be at most 999, and stable
tags are required. The workflow injects the actual GitHub repository into the app's
update link, including when built in a fork.

## Set up Obtainium

Install [Obtainium](https://github.com/ImranR98/Obtainium/releases/latest), then either:

1. In Reader, open the information dialog and choose **Set up Obtainium updates**.
2. In Obtainium, choose **Add app** and use `https://github.com/scshiv29-dev/screenreader`.

The app link imports `config/obtainium.json`'s package/source configuration. Obtainium
then tracks GitHub Releases and handles update installation using the existing signing
identity. Each release exposes only one APK, so architecture or debug/release filters
are unnecessary. Configure automatic checks/installation preferences inside Obtainium.

The repository is initially empty: update tracking becomes useful after its first
signed release is published. Source publication and the first tag are the remaining
GitHub publication steps.
