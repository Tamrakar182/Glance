# Releasing

Pushing a tag such as `v0.3.0` makes GitHub build, test and sign that version and publish a release with the APK, its `mapping.txt` and checksums. It is public as soon as the workflow finishes.

## Once: the signing key

Android only installs an update signed with the same key. **If the key or its password is lost, nobody can update; back up both outside this folder.**

```sh
keytool -genkeypair -v -keystore ~/glance-release.jks -alias glance -keyalg RSA -keysize 4096 -validity 10000
```

Then add the repository secrets. `gh` asks for each value, so passwords stay out of the shell history:

```sh
base64 -i ~/glance-release.jks | gh secret set GLANCE_KEYSTORE_BASE64
gh secret set GLANCE_KEYSTORE_PASSWORD
gh secret set GLANCE_KEY_ALIAS      # glance
gh secret set GLANCE_KEY_PASSWORD   # the same as the keystore password, unless you chose another
```

To sign on your own computer, create `keystore.properties` in the project folder. Git ignores it.

```properties
storeFile=/absolute/path/to/glance-release.jks
storePassword=...
keyAlias=glance
keyPassword=...
```

`storeFile` must be the full path; Gradle does not understand `~`.

Use `--no-configuration-cache` with it, or Gradle keeps the passwords in `.gradle/configuration-cache`.

APKs up to 0.2.2 were signed with a debug key. A phone that has one must uninstall it before the first real release; export the settings first.

## Every release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add a `## <version>` section to `CHANGELOG.md`. It becomes the release notes.
3. Commit, wait for CI to pass, and try the build on a phone.
4. `git tag v<version>`, then `git push origin v<version>`.
5. When the workflow finishes, check the release page.

The workflow stops if the tag, `versionName` and changelog disagree, or if the key is missing.
