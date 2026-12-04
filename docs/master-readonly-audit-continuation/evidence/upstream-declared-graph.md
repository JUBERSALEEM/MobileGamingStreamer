# Upstream declared graph — NOT a resolved graph

Fixed commit cca548ab7942ab50d34dede272d5da90d46c6b67. All modules listed because library exposes transports beyond RTMP even though app excludes vendor RTMP. Conflict resolution and publication POM contents remain unknown.

## library
SHA256 `c56403e96dd7c828d65b9f5eeeb5f438cd96a83b453d26161d55e54c3cd85d92`

- 42: `implementation(libs.kotlinx.coroutines.android)`
- 43: `api(project(":encoder"))`
- 44: `api(project(":rtmp"))`
- 45: `api(project(":rtsp"))`
- 46: `api(project(":srt"))`
- 47: `api(project(":udp"))`
- 48: `api(project(":whip"))`
- 49: `api(project(":common"))`
## encoder
SHA256 `b3861739be09384a4664b1ef8f86df7952ae25e596162d2cf2cf1b08b9b3efb5`

- 42: `implementation(libs.kotlinx.coroutines.android)`
- 44: `api(libs.androidx.annotation)`
- 45: `api(project(":common"))`
## common
SHA256 `3fc6b937cb79f7363d1308e1c04760b9ed1bbc1a9b8dcc9a9d4bd60585fd4380`

- 42: `implementation(libs.ktor.network)`
- 43: `implementation(libs.ktor.network.tls)`
- 44: `implementation(libs.androidx.annotation)`
- 45: `implementation(libs.kotlinx.coroutines.android)`
## rtmp
SHA256 `9bfa2850807fbab7e048833ea1c47bb2e3f0c6d37621d54fd0d28323a7e5456f`

- 42: `implementation(libs.kotlinx.coroutines.android)`
- 46: `api(project(":common"))`
## rtsp
SHA256 `ea64a205431f66670cf5403a1f92aeb173f30467429beaf5d374b9c272986c52`

- 42: `implementation(libs.kotlinx.coroutines.android)`
- 46: `api(project(":common"))`
## srt
SHA256 `611531f2bf0ce1464f2751617ebebfaf4f3de6c1fc5d6762e0ad5059665f2a02`

- 42: `implementation(libs.kotlinx.coroutines.android)`
- 46: `api(project(":common"))`
## udp
SHA256 `e5e618af68e0e6966c6acc6e894d85467f3fe199edc50fe90a3f28409250d77b`

- 41: `implementation(libs.kotlinx.coroutines.android)`
- 45: `implementation(project(":srt"))`
- 46: `api(project(":common"))`
## whip
SHA256 `dc874e415fea797c6a60c558434ebd8dd6de66ae06c5623c7b951a19c0f82c7e`

- 42: `implementation(libs.kotlinx.coroutines.android)`
- 46: `implementation(libs.bouncycastle.bcprov)`
- 47: `implementation(libs.bouncycastle.bctls)`
- 48: `implementation(libs.bouncycastle.bcpkix)`
- 49: `implementation(project(":rtsp"))`
- 50: `api(project(":common"))`
