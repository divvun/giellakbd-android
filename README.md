# giellakbd-android

An Android keyboard for marginalised languages, built on Google's LatinIME (the AOSP keyboard). It uses [Divvun Runtime](https://github.com/divvun/divvun-runtime) for spelling suggestions and [Pahkat](https://github.com/divvun/pahkat-next) to download and update what they need. It runs on Android 8 and later, on 64-bit ARM.

## How it fits together

Keyboard layouts are written once per language as [kbdgen](https://github.com/divvun/kbdgen) bundles, in the `keyboard-*` repositories under [giellalt](https://github.com/giellalt) (for example [`sms.yaml`](https://github.com/giellalt/keyboard-sms/blob/main/sms.kbdgen/layouts/sms.yaml)). The same layout produces keyboards for Android, iOS, macOS, Windows and the other platforms kbdgen supports.

On Android, one app ships many languages. Two bundles define which languages go into which app, and each is published as its own app on Google Play:

- [divvun-dev-keyboard](https://github.com/divvun/divvun-dev-keyboard): the testing app.
- [divvun-keyboard](https://github.com/divvun/divvun-keyboard): the production app.

kbdgen turns a bundle into an Android project. It clones this repository, generates the layouts, strings, input method subtypes and launcher icons, writes `app/local.gradle`, and runs `./gradlew assembleRelease`.

This repository alone doesn't produce a usable keyboard: the layouts and language resources come from kbdgen. To work on it, generate a project with kbdgen and work in that.

## Building

### Prerequisites

- **kbdgen**: install it as described in [kbdgen's README](https://github.com/divvun/kbdgen#installation).
- **ImageMagick**: kbdgen uses its `convert` command to resize the launcher icon. On macOS, `imagemagick@6` is known to work:

  ```sh
  brew install imagemagick@6
  echo 'export PATH="/opt/homebrew/opt/imagemagick@6/bin:$PATH"' >> ~/.zshrc
  ```

- **Android SDK and JDK 17 or newer**: Android Studio includes both.

### Generating a project

```sh
git clone https://github.com/divvun/divvun-dev-keyboard.git
kbdgen fetch --bundle-path divvun-dev-keyboard/divvun-dev.kbdgen
kbdgen target --bundle-path divvun-dev-keyboard/divvun-dev.kbdgen --output-path build/android android build
```

`kbdgen fetch` downloads the language layouts the combined bundle lists. `kbdgen target … android build` then generates the project in `build/android/repo` and runs an unsigned release build. Open `build/android/repo` in Android Studio.

To regenerate the layouts and resources without cloning again, run the same `kbdgen target` command with `android generate` instead of `android build`.

### Making changes

The generated project is a git clone of this repository, so you can commit and push from it directly. `git status` will also list everything kbdgen generated. Commit only your own changes, not the generated files.

kbdgen always clones `main` from GitHub, so a change only reaches kbdgen builds (including releases) once it's merged to `main`.

## Spelling suggestions

Each language's spellers come in a proofing bundle, a `.drb` file, inside the Pahkat package `main/proofing-<language>` on [pahkat-3.giellalt.org](https://pahkat-3.giellalt.org). kbdgen writes the package, the bundle's path in it and the app's channel into each layout's `assets/layouts/<tag>.json`:

```json
"proofing": {
  "package": "main/proofing-crk",
  "path": "share/divvun/proofing/crk-Cans.drb",
  "channel": "stable"
}
```

`app/src/main/java/no/divvun/proofing` does the rest:

- `ProofingPackages` installs the packages of the enabled keyboards, keeps them updated, and removes one when the last keyboard that uses it is turned off, unless no keyboard is left on. It is the only code that calls Pahkat's client, `no.divvun:pahkat-mobile`. Downloads wait for an unmetered network unless the user asks for one on mobile data, in the "Spelling suggestions" settings. An app of the `dev` channel offers updates there instead of downloading them, since development builds are never published as patches.
- `Spellers` opens the bundles where they lie, in the package's `package.pkt.box`, with `no.divvun:divvun-runtime-android`. The keyboard and Android's spell checker share one loaded speller for each language.

`assets/pahkat-keys.styx` is the list of keys the client trusts, byte for byte the one the server publishes at `/v1/keys`.

To try an app against another server, override the string `pahkat_server` and that asset in `app/src/debug`, and allow cleartext traffic there if the server has no TLS.

## Native libraries

Every native library comes with a dependency, for `arm64-v8a` only. Google Play refuses an app with a library that a phone with 16 KB memory pages cannot load, so `check<Variant>PageSizes` fails the build for one.

## Licences

The About page lists the open-source software in the app: what Pahkat's client and Divvun Runtime say they are made of, and what `assets/licences/libraries.json` names, with each licence's text beside it. A new dependency goes into that file, with the start of its Maven artifacts' names if one of those two lists them as well, so that it is shown once.

## Releases

This repository has no CI of its own. Releases are built on Buildkite by [divvun-actions](https://github.com/divvun/divvun-actions). Each `main` build of divvun-keyboard or divvun-dev-keyboard runs kbdgen, which picks up this repository's `main`, and uploads the signed APK to the alpha track on Google Play.

kbdgen writes the signing configuration to `app/local.gradle` from the `ANDROID_KEYSTORE`, `ANDROID_KEYALIAS`, `STORE_PW` and `KEY_PW` environment variables. For a signed build by hand, write `app/local.gradle` yourself (it's ignored by git):

```gradle
ext.app = [
    storeFile: "path/to/keystore.jks",
    keyAlias: "alias",
    storePassword: "password",
    keyPassword: "password",
    packageName: "com.example.package",
    versionCode: 1,
    versionName: "1.0.0"
]
```

## License

Apache License 2.0. See [LICENSE](LICENSE).
