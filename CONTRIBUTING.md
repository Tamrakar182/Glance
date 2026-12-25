# Contributing

Bug reports are welcome; the form asks for what is needed. For a new feature, open an issue before writing code. Glance leaves many things out on purpose.

## Constraints

- Pure Kotlin on Canvas. No Compose, XML layouts, native code or UI libraries.
- No runtime dependencies beyond the Kotlin standard library. Test dependencies are fine.
- No ads, analytics, accessibility service, device admin or `QUERY_ALL_PACKAGES`.
- Icon packs, folders, widgets and hidden apps are out of scope.
- Olauncher and other GPL launchers can give ideas, never code. Glance is MIT.

[CLAUDE.md](CLAUDE.md) has the full rules and code conventions. They apply to people as well as coding agents. [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains how the parts fit.

## Before a pull request

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

CI runs the same. If you changed a screen, look at it on an emulator and add a screenshot. If you add anything made by someone else, list it in `Credits.kt` and `THIRD_PARTY_NOTICES.md`.

By contributing, you agree that your work is released under the [MIT License](LICENSE).
