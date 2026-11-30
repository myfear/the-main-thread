import java.security.KeyPairGenerator;
import java.security.MessageDigest;

import javax.crypto.KEM;

class KemCheck {
    public static void main(String[] args) throws Exception {
        var partner = KeyPairGenerator.getInstance("ML-KEM-768").generateKeyPair();
        var kem = KEM.getInstance("ML-KEM");
        var sender = kem.newEncapsulator(partner.getPublic()).encapsulate();
        byte[] packet = sender.encapsulation();
        var recipient = kem.newDecapsulator(partner.getPrivate()).decapsulate(packet);

        System.out.println("Bytes sent: " + packet.length);
        System.out.println("Shared secret bytes: " + recipient.getEncoded().length);
        System.out.println("Secrets match: " + MessageDigest.isEqual(
                sender.key().getEncoded(), recipient.getEncoded()));
    }
}
