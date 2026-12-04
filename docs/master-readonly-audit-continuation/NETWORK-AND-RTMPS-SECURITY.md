# Network and complete real RTMPS source path

**Status: PARTIAL. Direct JAVA hostname-identification gap established S/U; exact packaged binary execution NOT VERIFIED.** No handshake/exploit tests/code changes.

## Construction and dependency selection

Independent: service -> DualOutputEngine -> OutputPipeline -> local RtmpClient. Shared: local MultiRtmpStream primary/secondary/extras each local RtmpClient. app excludes vendor RootEncoder:rtmp and includes project(:rtmp-transport); project api common:2.8.1. Intended local path clear; resolved graph/Dex needed to prove final duplicate/variant selection.

RtmpClient.kt:110–111 defaults JAVA, tlsHostVerification=false. OutputPipeline.configure sets audio/video/cache/retries, no true assignment; no app production true assignment found. connect parses URI, secure scheme endsWith(s), default443/1935; establishConnection -> TcpSocket -> common StreamSocket.createTcpSocket -> TcpStreamSocketJava. Pinned official source archive commit cca548ab7942ab50d34dede272d5da90d46c6b67 indexed/hashes recorded; not publication binary proof.

## TLS chain versus endpoint identity

Pinned Java socket builds SSLContext(TLS), init(null, optional custom TrustManager array or null, SecureRandom), creates UNCONNECTED SSLSocket, TCP connects/sets read timeout. Only if hostVerification true and API>=24 sets endpointIdentificationAlgorithm HTTPS and startHandshake. False returns without hostname algorithm; first read/write handshakes. App min29 satisfies API branch if flag enabled.

Null manager means provider default chain validation, **not trust-all**. Trusted chain alone doesn't verify requested host. No later hostname check found in reviewed local chain; wrong-host trusted certificate risk source-supported. SNI/provider behavior and exact packaged common must be tested; SNI isn't verification. addCertificates accepts arbitrary TrustManager; no app caller found. Custom chain manager can alter trust; must still require hostname and fail closed, not assume custom cert path actively used.

## Affected transport distinctions

| Path | Reachability | Conclusion |
|---|---|---|
| RTMP/JAVA |ordinary custom |unencrypted protocol/content/key |
| RTMPS/JAVA |ordinary custom/provider secure ingest |affected disabled flag S/U; default chain trust expected, runtime unverified |
| RTMPS/KTOR |local client option; no app assignment found |Ktor TLS builder sets serverName only if flag; exact selected Ktor validation not fully inspected; no exploit claim |
| RTMPT/RTMPTS |client supports; main validator/shared secondary reject other schemes; primary/import reachability not fully closed |TcpTunneledSocket uses HTTP(S)URLConnection defaults, NOT direct host flag/custom cert manager; don't assign Java bug wholesale |
| YouTube HTTPS |direct/chat |TLS-only transport, redirects false/default trust |
| YouTube gRPC |stream chat |TLS youtube.googleapis.com443, disableRetry; OkHttp binary unverified |
| Twitch TLS |chat |explicit HTTPS endpoint identification+handshake |

## Parsing, redirects, credentials and failures

StreamUrlValidator rejects whitespace/missing host/nonrtmp(s)/userinfo; app-path/port/routing more detailed parser responsibility. Common UrlParser splits query/app/stream/auth; local client requires app name. Case/escape/IPv6/fragment/port/userinfo/encoded-separator differences need table tests. YouTube parseStream prefers supplied valid RTMPS endpoint, falls back supplied RTMP when absent; no invented hostname.

RTMP handleMessages auth challenges Adobe/LLNW recreate same configured host; no redirect-follow implementation found in reviewed branch. reconnect library accepts backupURL, engine intends same original endpoint; assert caller cannot leak key to unreviewed alternate. HTTP API redirect-follow disabled. Tunneled HTTP doesn't disable redirect-follow and reads readBytes without cap: separate limited-reachability risk needing bounded-response/redirect tests, not proved ordinary streaming exploit.

RtmpClient logs raw server _error description (:502) and some onStatus messages (:537/:547); tunneled logs open URL/session path; sender exceptions direct Log. Central app sanitizer does not wrap these. Controlled server can echo canary key-shaped string: audit logcat/all exports/UI, not live secrets. Source bypass proved, actual credential leak not observed.

## Exact negative handshake suite required

Controlled Android trust fixture/private CA on actual local client/socket:
1 Valid chain+matching DNS SAN succeeds, media delivered.
2 Trusted chain WRONG host fails BEFORE RTMP auth/stream key.
3 Expired cert fails, retries no bypass.
4 Untrusted/selfsigned fails unless explicit authorized customCA case.
5 Real valid RTMPS provider with SNI/intermediates/IPv6 where supported succeeds.
6 Custom manager trusts intendedCA+host; wrong host still fails; manager exception fails closed.
7 Ktor/RTMPTS independently; redirects cross-host/http cannot forward secrets unnoticed.
8 Reconnect revalidates/no insecure downgrade/stale callback falseLIVE.

No local APK/AAB/AAR/JAR, JDK/SDK/Gradle; Maven/JitPack access outside allowed network. Packaged behavior cannot be confirmed here without supplied exact-source binary or authorized isolated build+tool access. Older release metadata not current source evidence. No release built/downloaded/published.

