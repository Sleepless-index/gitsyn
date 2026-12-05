package app.gitsync.git

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo
import org.eclipse.jgit.api.TransportCommand
import org.eclipse.jgit.errors.TransportException
import org.eclipse.jgit.transport.CredentialsProvider
import org.eclipse.jgit.transport.RemoteSession
import org.eclipse.jgit.transport.SshSessionFactory
import org.eclipse.jgit.transport.SshTransport
import org.eclipse.jgit.transport.URIish
import org.eclipse.jgit.util.FS
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

data class SshIdentity(val privateKey: String, val passphrase: String)

/** SSH transport for JGit on top of JSch. One app-wide key; host keys are trusted on first use. */
object Ssh {
    @Volatile var identity: () -> SshIdentity? = { null }
    @Volatile var knownHosts: File? = null

    init {
        // Android has no built-in Ed25519 / X25519, so route them through Bouncy Castle
        JSch.setConfig("ssh-ed25519", "com.jcraft.jsch.bc.SignatureEd25519")
        JSch.setConfig("ssh-ed448", "com.jcraft.jsch.bc.SignatureEd448")
        JSch.setConfig("keypairgen.eddsa", "com.jcraft.jsch.bc.KeyPairGenEdDSA")
        JSch.setConfig("xdh", "com.jcraft.jsch.bc.XDH")
    }

    private val SCP = Regex("^[\\w.-]+@[\\w.-]+:.+")

    fun isSshUrl(url: String) = url.trim().let { it.startsWith("ssh://") || SCP.matches(it) }

    /** Returns (private key, public key line). RSA 4096 is accepted by every host. */
    fun generate(comment: String): Pair<String, String> {
        val kp = KeyPair.genKeyPair(JSch(), KeyPair.RSA, 4096)
        val prv = ByteArrayOutputStream().also { kp.writePrivateKey(it) }
        val pub = ByteArrayOutputStream().also { kp.writePublicKey(it, comment) }
        kp.dispose()
        return prv.toString("UTF-8") to pub.toString("UTF-8").trim()
    }

    /** Validates an imported key and returns its public key line. */
    fun publicKey(privateKey: String, passphrase: String, comment: String): String {
        val kp = KeyPair.load(JSch(), normalise(privateKey).toByteArray(), null)
        if (kp.isEncrypted) require(kp.decrypt(passphrase)) { "Wrong passphrase" }
        val pub = ByteArrayOutputStream().also { kp.writePublicKey(it, comment) }
        kp.dispose()
        return pub.toString("UTF-8").trim()
    }

    fun normalise(key: String) = key.replace("\r\n", "\n").trim() + "\n"

    fun forgetHosts() {
        knownHosts?.delete()
    }

    fun <C : TransportCommand<C, *>> configure(command: C): C =
        command.setTransportConfigCallback { t -> if (t is SshTransport) t.sshSessionFactory = factory }

    /** known_hosts with one "host base64key" line each. A host we know must present a key we saved. */
    private class Hosts : HostKeyRepository {
        private fun entries(): List<Pair<String, ByteArray>> = knownHosts?.takeIf { it.isFile }?.readLines().orEmpty()
            .mapNotNull { l ->
                val parts = l.split(' ')
                if (parts.size == 2) parts[0] to Base64.getDecoder().decode(parts[1]) else null
            }

        override fun check(host: String, key: ByteArray): Int {
            val known = entries().filter { it.first == host }
            if (known.isEmpty()) {
                knownHosts?.appendText("$host ${Base64.getEncoder().encodeToString(key)}\n")
                return HostKeyRepository.OK
            }
            return if (known.any { it.second.contentEquals(key) }) HostKeyRepository.OK else HostKeyRepository.CHANGED
        }

        override fun add(hostkey: HostKey?, ui: UserInfo?) {}
        override fun remove(host: String?, type: String?) {}
        override fun remove(host: String?, type: String?, key: ByteArray?) {}
        override fun getKnownHostsRepositoryID(): String = knownHosts?.path ?: "none"
        override fun getHostKey(): Array<HostKey> = entries().map { HostKey(it.first, it.second) }.toTypedArray()
        override fun getHostKey(host: String?, type: String?): Array<HostKey> =
            getHostKey().filter { it.host == host && (type == null || it.type == type) }.toTypedArray()
    }

    private val factory = object : SshSessionFactory() {
        override fun getType() = "gitsync"

        override fun getSession(uri: URIish, credentialsProvider: CredentialsProvider?, fs: FS?, tms: Int): RemoteSession {
            val id = identity() ?: throw TransportException("Authentication failed: no SSH key. Add one in Settings.")
            val timeout = if (tms > 0) tms else 30_000
            try {
                val jsch = JSch()
                jsch.hostKeyRepository = Hosts()
                jsch.addIdentity(
                    "gitsync", normalise(id.privateKey).toByteArray(), null,
                    id.passphrase.takeIf { it.isNotEmpty() }?.toByteArray(),
                )
                val session = jsch.getSession(uri.user ?: "git", uri.host, if (uri.port > 0) uri.port else 22)
                session.setConfig("StrictHostKeyChecking", "yes")
                session.setConfig("PreferredAuthentications", "publickey")
                session.connect(timeout)
                return remote(session, timeout)
            } catch (e: Exception) {
                throw TransportException("SSH ${uri.host}: ${e.message}", e)
            }
        }
    }

    private fun remote(session: Session, connectTimeout: Int) = object : RemoteSession {
        override fun exec(commandName: String, timeout: Int): Process {
            val channel = session.openChannel("exec") as ChannelExec
            channel.setCommand(commandName)
            val toRemote = channel.outputStream
            val fromRemote = channel.inputStream
            val errors = channel.errStream
            channel.connect(if (timeout > 0) timeout * 1000 else connectTimeout)
            return object : Process() {
                override fun getOutputStream() = toRemote
                override fun getInputStream() = fromRemote
                override fun getErrorStream() = errors
                override fun waitFor(): Int {
                    while (!channel.isClosed) Thread.sleep(50)
                    return channel.exitStatus
                }
                override fun exitValue(): Int {
                    if (!channel.isClosed) throw IllegalThreadStateException()
                    return channel.exitStatus
                }
                override fun destroy() = channel.disconnect()
            }
        }

        override fun disconnect() = session.disconnect()
    }
}
