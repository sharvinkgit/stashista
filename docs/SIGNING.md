# Signing the release

- The release key (`stashista-release.jks`) and `keystore.properties` live in `~/.stashista/`, outside the repository.
  `keystore.properties` has four keys: `storeFile` (an absolute path), `storePassword`, `keyAlias`, `keyPassword`.
- The password is never in the repo, in CI or in logs. CI refuses to commit any `.jks`, `.keystore` or `keystore.properties`.
- Build a signed release: `./gradlew assembleRelease`. To read the properties from elsewhere, pass
  `-Pstashista.keystore=<path>` or set the environment variable `STASHISTA_KEYSTORE_PROPERTIES`.
- Without the key, `packageRelease` and `bundleRelease` fail with "Release signing key not found". CI has no key and
  passes `-Pstashista.unsignedRelease=true` to get an unsigned APK on purpose.
- Check the result: `apksigner verify --print-certs app-release.apk` and compare the SHA-256 with the key's fingerprint
  (`keytool -list -v -keystore <jks>`). The fingerprint is public.
- Back up: copy the `.jks` and the password to two places you control (for example a password manager and an offline
  drive). If the key is lost and the app does not use Play App Signing, updates are impossible. With Play App Signing, the upload key can be reset through Play Console.
- Debug builds use the id `com.stashista.app.debug` and the debug key, so they install next to the release app.
  The speed-test builds (`benchmarkRelease`, `nonMinifiedRelease`) keep `com.stashista.app` but are always signed with the debug key (forced in `app/build.gradle.kts`), never the release key.
