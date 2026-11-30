package com.example;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.bouncycastle.asn1.ASN1Encoding;
import org.bouncycastle.asn1.ASN1OctetString;
import org.bouncycastle.asn1.DEROctetString;
import org.bouncycastle.asn1.cms.AuthEnvelopedData;
import org.bouncycastle.asn1.cms.CMSObjectIdentifiers;
import org.bouncycastle.asn1.cms.ContentInfo;
import org.bouncycastle.asn1.cms.KEMRecipientInfo;
import org.bouncycastle.asn1.cms.KeyTransRecipientInfo;
import org.bouncycastle.asn1.cms.OtherRecipientInfo;
import org.bouncycastle.asn1.cms.RecipientInfo;
import org.bouncycastle.asn1.nist.NISTObjectIdentifiers;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.pkcs.RSAESOAEPparams;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.util.io.pem.PemReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.io.TempDir;

class PartnerExportIT {
    private static final Path PROJECT = Path.of("").toAbsolutePath();
    private static final String JAR = PROJECT.resolve("target/quarkus-app/quarkus-run.jar").toString();
    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final String PREPARE = PROJECT.resolve("scripts/prepare-lab.sh").toString();
    private static final String CSV = "lab/design.csv";
    private static final String RSA_PUBLIC = "lab/partner-rsa-public.pem";
    private static final String RSA_PRIVATE = "lab/partner-rsa-private.pem";
    private static final String KEM_PUBLIC = "lab/partner-mlkem-public.pem";
    private static final String KEM_PRIVATE = "lab/partner-mlkem-private.pem";
    private static final String SETTING = "EXPORT_RECIPIENT_PUBLIC_KEY";

    @TempDir
    Path work;
    private final StringBuilder transcript = new StringBuilder();
    private String writerKey;

    @BeforeEach
    void prepare() throws Exception {
        external(PREPARE);
    }

    @AfterEach
    void saveTranscript(TestInfo test) throws Exception {
        var output = Files.createDirectories(PROJECT.resolve("target/acceptance"));
        Files.writeString(output.resolve(test.getTestMethod().orElseThrow().getName() + ".txt"), transcript);
    }

    @Test
    void opensRsaExport() throws Exception {
        seal(RSA_PUBLIC, "design.cms");
        String header = inspect("design.cms");
        assertTrue(header.contains("RSA-OAEP"), header);
        assertTrue(header.contains("AES-256-GCM"), header);
        assertTrue(header.contains(fingerprint(RSA_PUBLIC)), header);

        var envelope = readEnvelope("design.cms");
        var recipient = KeyTransRecipientInfo.getInstance(onlyRecipient(envelope).getInfo());
        var keyEncryption = recipient.getKeyEncryptionAlgorithm();
        assertEquals(PKCSObjectIdentifiers.id_RSAES_OAEP, keyEncryption.getAlgorithm());
        var oaep = RSAESOAEPparams.getInstance(keyEncryption.getParameters());
        assertEquals(NISTObjectIdentifiers.id_sha256, oaep.getHashAlgorithm().getAlgorithm());
        assertEquals(PKCSObjectIdentifiers.id_mgf1, oaep.getMaskGenAlgorithm().getAlgorithm());
        assertEquals(NISTObjectIdentifiers.id_sha256,
                AlgorithmIdentifier.getInstance(oaep.getMaskGenAlgorithm().getParameters()).getAlgorithm());
        assertEquals(PKCSObjectIdentifiers.id_pSpecified, oaep.getPSourceAlgorithm().getAlgorithm());
        assertEquals(0, ASN1OctetString.getInstance(oaep.getPSourceAlgorithm().getParameters()).getOctets().length);

        String dump = external("openssl", "cms", "-cmsout", "-print", "-inform", "DER", "-in", "design.cms");
        assertTrue(dump.contains("rsaesOaep"), dump);
        assertTrue(dump.contains("mgf1"), dump);
        assertTrue(dump.lines().filter(line -> line.contains("sha256")).count() >= 2, dump);
        assertTrue(dump.contains("aes-256-gcm"), dump);
        cli(0, "open", "--in", "design.cms", "--key", RSA_PRIVATE, "--out", "lab/first.csv");
        external("cmp", CSV, "lab/first.csv");
        external("openssl", "cms", "-decrypt", "-binary", "-inform", "DER", "-in", "design.cms",
                "-inkey", RSA_PRIVATE, "-out", "lab/openssl.csv");
        external("cmp", CSV, "lab/openssl.csv");
    }

    @Test
    void opensSingleMlKemExport() throws Exception {
        seal(KEM_PUBLIC, "design-pq.cms");
        String header = inspect("design-pq.cms");
        assertTrue(header.contains("ML-KEM-768"), header);
        assertTrue(header.contains("AES-256-GCM"), header);
        assertTrue(header.contains("HKDF-SHA-256"), header);
        assertTrue(header.contains("Recipients: 1"), header);
        assertFalse(header.contains("RSA"), header);
        assertTrue(header.contains(fingerprint(KEM_PUBLIC)), header);
        var recipient = OtherRecipientInfo.getInstance(onlyRecipient(readEnvelope("design-pq.cms")).getInfo());
        assertEquals(CMSObjectIdentifiers.id_ori_kem, recipient.getType());
        var kem = KEMRecipientInfo.getInstance(recipient.getValue());
        assertEquals(NISTObjectIdentifiers.id_alg_ml_kem_768, kem.getKem().getAlgorithm());
        assertEquals(PKCSObjectIdentifiers.id_alg_hkdf_with_sha256, kem.getKdf().getAlgorithm());
        assertEquals(NISTObjectIdentifiers.id_aes256_wrap, kem.getWrap().getAlgorithm());
        assertEquals(32, kem.getKekLength());
        assertEquals(1088, kem.getKemct().getOctets().length);
        cli(0, "open", "--in", "design-pq.cms", "--key", KEM_PRIVATE, "--out", "lab/second.csv");
        external("cmp", CSV, "lab/second.csv");
    }

    @Test
    void rejectsBothWrongPrivateKeys() throws Exception {
        seal(KEM_PUBLIC, "design-pq.cms");
        assertOpenFails("design-pq.cms", RSA_PRIVATE, "lab/wrong-rsa.csv");
        external("test", "!", "-e", "lab/wrong-rsa.csv");
        external("openssl", "genpkey", "-algorithm", "ML-KEM-768", "-out", "lab/unrelated-private.pem");
        assertOpenFails("design-pq.cms", "lab/unrelated-private.pem", "lab/wrong-kem.csv");
        external("test", "!", "-e", "lab/wrong-kem.csv");
    }

    @Test
    void opensSavedRsaExportAfterSwitch() throws Exception {
        seal(RSA_PUBLIC, "design.cms");
        external("cp", "design.cms", "saved-before-migration.cms");
        // Re-running the lab setup must preserve the private key needed by the backup.
        external(PREPARE);
        seal(KEM_PUBLIC, "design-pq.cms");
        assertEquals(CMSObjectIdentifiers.id_ori_kem,
                OtherRecipientInfo.getInstance(onlyRecipient(readEnvelope("design-pq.cms")).getInfo()).getType());
        cli(0, "open", "--in", "saved-before-migration.cms", "--key", RSA_PRIVATE, "--out", "lab/saved.csv");
        external("cmp", CSV, "lab/saved.csv");
        external("cmp", "design.cms", "saved-before-migration.cms");
    }

    @Test
    void rejectsAlteredTagAndPreservesDestination() throws Exception {
        seal(KEM_PUBLIC, "design-pq.cms");
        var original = readEnvelope("design-pq.cms");
        byte[] mac = original.getMac().getOctets().clone();
        mac[0] ^= 1;
        var changed = new AuthEnvelopedData(original.getOriginatorInfo(), original.getRecipientInfos(),
                original.getAuthEncryptedContentInfo(), original.getAuthAttrs(), new DEROctetString(mac),
                original.getUnauthAttrs());
        var contentInfo = new ContentInfo(CMSObjectIdentifiers.authEnvelopedData, changed);
        Files.write(work.resolve("altered.cms"), contentInfo.getEncoded(ASN1Encoding.DER));
        transcript.append("# Toggled bit 0 of authEnvelopedData.mac[0] in a DER copy named altered.cms.\n");
        assertArrayEquals(mac, readEnvelope("altered.cms").getMac().getOctets());
        assertEquals(inspect("design-pq.cms"), inspect("altered.cms"));
        assertOpenFails("altered.cms", KEM_PRIVATE, "lab/absent.csv");
        external("test", "!", "-e", "lab/absent.csv");
        Files.writeString(work.resolve("lab/sentinel.txt"), "keep these bytes\n");
        external("cp", "lab/sentinel.txt", "lab/existing.csv");
        assertOpenFails("altered.cms", KEM_PRIVATE, "lab/existing.csv");
        external("cmp", "lab/sentinel.txt", "lab/existing.csv");
    }

    private AuthEnvelopedData readEnvelope(String path) throws Exception {
        var content = ContentInfo.getInstance(Files.readAllBytes(work.resolve(path)));
        assertEquals(CMSObjectIdentifiers.authEnvelopedData, content.getContentType());
        var data = AuthEnvelopedData.getInstance(content.getContent());
        assertEquals(NISTObjectIdentifiers.id_aes256_GCM,
                data.getAuthEncryptedContentInfo().getContentEncryptionAlgorithm().getAlgorithm());
        return data;
    }

    private RecipientInfo onlyRecipient(AuthEnvelopedData envelope) {
        var recipients = envelope.getRecipientInfos();
        assertEquals(1, recipients.size());
        return RecipientInfo.getInstance(recipients.getObjectAt(0));
    }

    private String fingerprint(String key) throws Exception {
        try (var pem = new PemReader(Files.newBufferedReader(work.resolve(key)))) {
            byte[] spki = pem.readPemObject().getContent();
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(spki));
        }
    }

    private void seal(String publicKey, String destination) throws Exception {
        writerKey = publicKey;
        cli(0, "seal", "--in", CSV, "--out", destination);
    }

    private String inspect(String file) throws Exception {
        return run(List.of(JAVA, "-jar", JAR, "inspect", "--in", file), null, 0);
    }

    private String cli(int expected, String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(JAVA, "-jar", JAR));
        command.addAll(List.of(arguments));
        return run(command, writerKey, expected);
    }

    private void assertOpenFails(String file, String privateKey, String output) throws Exception {
        String message = cli(1, "open", "--in", file, "--key", privateKey, "--out", output);
        assertEquals("open: could not authenticate envelope with the supplied key", message.strip());
    }

    private String external(String... arguments) throws Exception {
        return run(List.of(arguments), null, 0);
    }

    private String run(List<String> command, String recipient, int expected) throws Exception {
        String display = String.join(" ", command).replace(JAVA, "java").replace(PROJECT.toString(), "$PROJECT");
        var process = new ProcessBuilder(command).directory(work.toFile()).redirectErrorStream(true);
        process.environment().remove(SETTING);
        if (recipient != null) {
            process.environment().put(SETTING, recipient);
            display = SETTING + "=" + recipient + " " + display;
        }
        transcript.append("$ ").append(display).append('\n');
        Path output = work.resolve("last-command.log");
        var child = process.redirectOutput(output.toFile()).start();
        try {
            assertTrue(child.waitFor(60, TimeUnit.SECONDS), "Timed out: " + display);
            String log = Files.readString(output);
            transcript.append(log).append("[exit ").append(child.exitValue()).append("]\n");
            assertEquals(expected, child.exitValue(), display + "\n" + log);
            return log;
        } finally {
            if (child.isAlive()) {
                child.destroyForcibly().waitFor();
            }
        }
    }
}
