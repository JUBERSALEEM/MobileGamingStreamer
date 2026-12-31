package com.pedro.rtmp.utils.socket

import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

internal data class TlsTestIdentity(
  val serverContext: SSLContext,
  val trustManager: TrustManager,
  val certificate: X509Certificate
)

/** Uses a per-test local certificate; no public CA, network access or system trust changes. */
internal object TlsTestFixtures {
  fun create(san: String? = "dns:localhost", commonName: String = "localhost"): TlsTestIdentity {
    val directory = java.nio.file.Files.createTempDirectory("rtmp-tls-test-").toFile()
    try {
      val keytoolName = if (System.getProperty("os.name").contains("windows", ignoreCase = true))
        "keytool.exe" else "keytool"
      val keytool = File(File(System.getProperty("java.home"), "bin"), keytoolName)
      assertTrue("JDK keytool is required for the TLS fixture", keytool.isFile)
      val keyStoreFile = File(directory, "server.p12")
      val keytoolOutput = File(directory, "keytool-output.txt")
      val command = mutableListOf(
        keytool.absolutePath, "-genkeypair", "-noprompt", "-alias", "server",
        "-keyalg", "RSA", "-keysize", "2048", "-validity", "3650",
        "-dname", "CN=$commonName"
      )
      san?.let { command.addAll(listOf("-ext", "SAN=$it")) }
      command.addAll(listOf(
        "-storetype", "PKCS12", "-keystore", keyStoreFile.absolutePath,
        "-storepass", "changeit", "-keypass", "changeit"
      ))
      val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(keytoolOutput).start()
      val finished = process.waitFor(30, TimeUnit.SECONDS)
      if (!finished) process.destroyForcibly()
      val output = keytoolOutput.takeIf { it.isFile }?.readText().orEmpty()
      assertTrue("Could not generate test certificate: $output", finished)
      assertEquals("Could not generate test certificate: $output", 0, process.exitValue())

      val password = "changeit".toCharArray()
      val keyStore = KeyStore.getInstance("PKCS12").apply {
        keyStoreFile.inputStream().use { load(it, password) }
      }
      val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
        init(keyStore, password)
      }
      val serverContext = SSLContext.getInstance("TLS").apply {
        init(keyManagers.keyManagers, null, SecureRandom())
      }
      val trustStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null, null)
        setCertificateEntry("server", keyStore.getCertificate("server"))
      }
      val trustManagers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
        init(trustStore)
      }.trustManagers
      val trustManager = trustManagers.first { it is X509TrustManager }
      return TlsTestIdentity(serverContext, trustManager, keyStore.getCertificate("server") as X509Certificate)
    } finally {
      directory.deleteRecursively()
    }
  }
}
