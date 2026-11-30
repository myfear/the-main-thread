package com.example;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.interfaces.RSAKey;

import org.bouncycastle.asn1.ASN1Encoding;
import org.bouncycastle.asn1.cms.ContentInfo;
import org.bouncycastle.asn1.nist.NISTObjectIdentifiers;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.cms.CMSAlgorithm;
import org.bouncycastle.cms.CMSAuthEnvelopedData;
import org.bouncycastle.cms.CMSAuthEnvelopedDataGenerator;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.Recipient;
import org.bouncycastle.cms.jcajce.JceCMSContentEncryptorBuilder;
import org.bouncycastle.cms.jcajce.JceKEMAuthEnvelopedRecipient;
import org.bouncycastle.cms.jcajce.JceKEMRecipientInfoGenerator;
import org.bouncycastle.cms.jcajce.JceKeyTransAuthEnvelopedRecipient;
import org.bouncycastle.cms.jcajce.JceKeyTransRecipientInfoGenerator;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.bouncycastle.operator.OutputAEADEncryptor;

final class Envelope {
    private Envelope() {
    }

    static byte[] seal(byte[] plaintext, Path publicKeyFile) throws Exception {
        var info = PemKeys.publicKeyInfo(publicKeyFile);
        var oid = info.getAlgorithm().getAlgorithm();
        if (!PKCSObjectIdentifiers.rsaEncryption.equals(oid) && !NISTObjectIdentifiers.id_alg_ml_kem_768.equals(oid)) {
            throw new IllegalArgumentException("Unsupported public key. Use RSA-2048 or ML-KEM-768.");
        }
        var key = new JcaPEMKeyConverter().setProvider("BC").getPublicKey(info);
        byte[] id = MessageDigest.getInstance("SHA-256").digest(info.getEncoded(ASN1Encoding.DER));
        var generator = new CMSAuthEnvelopedDataGenerator();
        if (key instanceof RSAKey rsa) {
            if (rsa.getModulus().bitLength() != 2048) {
                throw new IllegalArgumentException("This RSA profile requires a 2048-bit modulus.");
            }
            generator.addRecipientInfoGenerator(new JceKeyTransRecipientInfoGenerator(id, EnvelopeHeader.OAEP, key)
                    .setProvider("BC"));
        } else {
            generator.addRecipientInfoGenerator(new JceKEMRecipientInfoGenerator(id, key, CMSAlgorithm.AES256_WRAP)
                    .setKDF(CMSAlgorithm.SHA256_HKDF).setProvider("BC"));
        }
        var encryptor = (OutputAEADEncryptor) new JceCMSContentEncryptorBuilder(CMSAlgorithm.AES256_GCM)
                .setProvider("BC").build();
        var envelope = generator.generate(new CMSProcessableByteArray(plaintext), encryptor);
        return envelope.toASN1Structure().getEncoded(ASN1Encoding.DER);
    }

    static String inspect(byte[] der) {
        return EnvelopeHeader.read(ContentInfo.getInstance(der)).describe();
    }

    static byte[] open(byte[] der, Path privateKeyFile) throws Exception {
        var info = ContentInfo.getInstance(der);
        var header = EnvelopeHeader.read(info);
        var key = new JcaPEMKeyConverter().setProvider("BC").getPrivateKey(PemKeys.privateKeyInfo(privateKeyFile));
        Recipient recipient = switch (header.protection()) {
            case RSA -> new JceKeyTransAuthEnvelopedRecipient(key).setProvider("BC").setKeySizeValidation(true);
            case ML_KEM -> new JceKEMAuthEnvelopedRecipient(key).setProvider("BC").setKeySizeValidation(true);
        };
        var envelope = new CMSAuthEnvelopedData(info);
        // Read through the GCM tag check before the caller can write any plaintext.
        return envelope.getRecipientInfos().iterator().next().getContent(recipient);
    }
}
