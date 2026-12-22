package com.pedro.rtmp.utils.socket

import java.io.IOException

/** Stable, secret-free marker for a certificate-chain or hostname-verification failure. */
class TlsCertificateValidationException(cause: Throwable? = null) :
    IOException("TLS certificate or hostname validation failed", cause)
