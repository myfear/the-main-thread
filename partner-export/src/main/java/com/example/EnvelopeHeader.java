package com.example;

import java.util.HexFormat;

import org.bouncycastle.asn1.ASN1OctetString;
import org.bouncycastle.asn1.DERNull;
import org.bouncycastle.asn1.cms.AuthEnvelopedData;
import org.bouncycastle.asn1.cms.CMSObjectIdentifiers;
import org.bouncycastle.asn1.cms.ContentInfo;
import org.bouncycastle.asn1.cms.GCMParameters;
import org.bouncycastle.asn1.cms.KEMRecipientInfo;
import org.bouncycastle.asn1.cms.KeyTransRecipientInfo;
import org.bouncycastle.asn1.cms.OtherRecipientInfo;
import org.bouncycastle.asn1.cms.RecipientIdentifier;
import org.bouncycastle.asn1.cms.RecipientInfo;
import org.bouncycastle.asn1.nist.NISTObjectIdentifiers;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.pkcs.RSAESOAEPparams;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.cms.CMSAlgorithm;

record EnvelopeHeader(Protection protection, String recipientId) {
    enum Protection {
        RSA, ML_KEM
    }

    private static final AlgorithmIdentifier SHA256 = new AlgorithmIdentifier(CMSAlgorithm.SHA256, DERNull.INSTANCE);
    static final AlgorithmIdentifier OAEP = new AlgorithmIdentifier(CMSAlgorithm.RSA_OAEP, new RSAESOAEPparams(
            SHA256, new AlgorithmIdentifier(PKCSObjectIdentifiers.id_mgf1, SHA256),
            RSAESOAEPparams.DEFAULT_P_SOURCE_ALGORITHM));
    private static final AlgorithmIdentifier ML_KEM_768 = new AlgorithmIdentifier(NISTObjectIdentifiers.id_alg_ml_kem_768);
    private static final AlgorithmIdentifier AES_WRAP = new AlgorithmIdentifier(CMSAlgorithm.AES256_WRAP);

    static EnvelopeHeader read(ContentInfo info) {
        require(CMSObjectIdentifiers.authEnvelopedData.equals(info.getContentType()), "Expected CMS AuthEnvelopedData.");
        var envelope = AuthEnvelopedData.getInstance(info.getContent());
        var content = envelope.getAuthEncryptedContentInfo();
        var cipher = content.getContentEncryptionAlgorithm();
        require(CMSObjectIdentifiers.data.equals(content.getContentType()) && content.getEncryptedContent() != null
                && CMSAlgorithm.AES256_GCM.equals(cipher.getAlgorithm()), "Expected AES-256-GCM encrypted data.");
        var gcm = GCMParameters.getInstance(cipher.getParameters());
        require(gcm != null && gcm.getNonce().length == 12 && gcm.getIcvLen() == 16
                && envelope.getMac().getOctets().length == 16, "Unsupported GCM nonce or tag size.");

        var recipients = envelope.getRecipientInfos();
        require(recipients.size() == 1, "Expected exactly one CMS recipient.");
        var recipient = RecipientInfo.getInstance(recipients.getObjectAt(0)).getInfo();
        if (recipient instanceof KeyTransRecipientInfo rsa) {
            require(OAEP.equals(rsa.getKeyEncryptionAlgorithm()) && rsa.getEncryptedKey().getOctets().length == 256,
                    "Unsupported RSA key transport or OAEP parameters.");
            return new EnvelopeHeader(Protection.RSA, subjectKeyId(rsa.getRecipientIdentifier()));
        }
        if (recipient instanceof OtherRecipientInfo other && CMSObjectIdentifiers.id_ori_kem.equals(other.getType())) {
            var kem = KEMRecipientInfo.getInstance(other.getValue());
            require(ML_KEM_768.equals(kem.getKem()) && CMSAlgorithm.SHA256_HKDF.equals(kem.getKdf())
                    && AES_WRAP.equals(kem.getWrap()) && kem.getKekLength() == 32
                    && kem.getKemct().getOctets().length == 1088 && kem.getEncryptedKey().getOctets().length == 40,
                    "Unsupported CMS KEM recipient parameters.");
            return new EnvelopeHeader(Protection.ML_KEM, subjectKeyId(kem.getRecipientIdentifier()));
        }
        throw new IllegalArgumentException("Unsupported CMS recipient type.");
    }

    private static String subjectKeyId(RecipientIdentifier recipient) {
        require(recipient.isTagged(), "Expected a subject key identifier.");
        byte[] id = ASN1OctetString.getInstance(recipient.getId()).getOctets();
        require(id.length == 32, "Expected a SHA-256 recipient identifier.");
        return HexFormat.of().formatHex(id);
    }

    private static void require(boolean accepted, String message) {
        if (!accepted) {
            throw new IllegalArgumentException(message);
        }
    }

    String describe() {
        String common = """
                CMS: AuthEnvelopedData
                Content: AES-256-GCM (%s)
                Recipients: 1
                Recipient ID: %s
                """.formatted(CMSAlgorithm.AES256_GCM, recipientId);
        return common + switch (protection) {
            case RSA -> "Key protection: RSA-OAEP (%s)%nOAEP: SHA-256, MGF1-SHA-256, empty label"
                    .formatted(OAEP.getAlgorithm());
            case ML_KEM -> "Key protection: ML-KEM-768 (%s)%nKDF: HKDF-SHA-256 (%s)%nKey wrap: AES-256 Key Wrap (%s)"
                    .formatted(ML_KEM_768.getAlgorithm(), CMSAlgorithm.SHA256_HKDF.getAlgorithm(), AES_WRAP.getAlgorithm());
        };
    }
}
