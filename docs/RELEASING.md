# Release compatibility

Keep package `app.nagisumi.files`, app manifest/exported component contracts and
the existing Nagisumi signer. Only the unchanged local Gradle hook loads
`keystore/keystore.properties` when present. Never commit signing material, copy it
into CI, or substitute a new key for an official update. Keep version codes increasing.

The stable permission is `app.nagisumi.permission.SUITE_RELEASE`; debug continues to
use `app.nagisumi.permission.SUITE`. Preserve signature protection and existing data
authorities, including the installed behavior of production and debug variants.

A future unified release uses central catalog asset names
`nagisumi-files-X.Y.Z-arm64-v8a-release.apk`,
`nagisumi-files-X.Y.Z-armeabi-v7a-release.apk`, and
`nagisumi-files-X.Y.Z-universal-release.apk`. The Nagisumi launcher v0.1.0 resolves APKs
against the release containing the catalog rather than scanning app repositories.
Do not replace existing released binaries. Mirror tested signed APKs into a future
central suite release with their exact package, certificate fingerprint, version and SHA-256.
