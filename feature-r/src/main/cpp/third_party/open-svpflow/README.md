# OpenSVPFlow for Android

The ARM64 libraries in `src/main/jniLibs/arm64-v8a` and the C API header here come from [open-svpflow 0.1.4](https://github.com/Z1xus/open-svpflow/tree/badc0debd33fe4034d0557bc736b9e0b7cfaf784) under Apache-2.0. The Android changes are in `android.patch`. The APK includes the upstream and dependency licenses in `assets/licenses`.

To rebuild on a host with the Android NDK and the Rust toolchain declared by upstream, run from the upstream checkout. Set the linker to the NDK's ARM64 API 29 Clang executable for the host platform.

```sh
git checkout badc0debd33fe4034d0557bc736b9e0b7cfaf784
git apply /path/to/feature-r/src/main/cpp/third_party/open-svpflow/android.patch
rustup target add aarch64-linux-android
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=/path/to/ndk/clang
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS='-C link-arg=--target=aarch64-linux-android29'
cargo build --locked --release --target aarch64-linux-android -p svpflow-capi -p svpflow1 -p svpflow2
```

Copy `libopen_svpflow.so`, `libsvpflow1_vs.so`, and `libsvpflow2_vs.so` from `target/aarch64-linux-android/release` to the library directory above. Android extracts these libraries so OpenSVPFlow can load its two plugins from the application's `nativeLibraryDir`.
