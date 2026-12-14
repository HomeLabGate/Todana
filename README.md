# Nagisumi Files

Standalone Android source for the Nagisumi files companion. The application and only its
required shared source modules were extracted from
[Nagisumi v0.1.0](https://github.com/HomeLabGate/Nagisumi/tree/7c51e3a584a66e52fb923a4c65fcfa292093ea0f).
Application behavior and runtime package contracts are unchanged. Vendored dependencies at
that public commit: `:core:common`, `:core:contracts`, `:core:crash`, `:core:design`, `:core:files`, `:core:media`, `:core:servers`. `SOURCE_COMMIT` identifies the snapshot; keep shared fixes
synchronized upstream instead of silently changing only this copy.

## Build and test

Install JDK 21 and Android SDK Platform 37.2. With Android SDK configured:

```sh
./gradlew :apps:files:assembleDebug :apps:files:lintDebug testDebugUnitTest
./gradlew :apps:files:assembleRelease
```

Production package: `app.nagisumi.files`. Debug package: `app.nagisumi.files.debug`.
The public baseline is version `0.1.0`, code `10`. The second build remains unsigned
unless the owner supplies the established suite signer locally through the existing hook.
See [release compatibility](docs/RELEASING.md) before distributing updates.

[Install the current official APK through Nagisumi Releases](https://github.com/HomeLabGate/Nagisumi/releases/latest).
An independent source checkout is not a separate launcher update feed.

## License

Code is GPL-3.0-or-later. See [LICENSE](LICENSE), [NOTICE](NOTICE), and
[THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES.md). Upstream credits and branding rights remain
unchanged. This source snapshot excludes signing material, private assets, binaries built from
the project, and Git history.
