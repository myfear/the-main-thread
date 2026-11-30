# Partner export

Encrypt a design file for a manufacturing partner, change the writer from RSA-2048 to ML-KEM-768, and open exports from both generations with the same Quarkus CLI. Both formats use CMS AuthEnvelopedData with AES-256-GCM.

Follow the walkthrough in [Can AI Crack RSA Encryption? What Claude’s Result Means for Your Files](https://www.the-main-thread.com/p/can-ai-crack-rsa-encryption).

## Build and prepare the lab

Run the commands from this directory in a POSIX shell. The example was verified with Eclipse Temurin **21.0.13.1+2**, the Maven **3.9.16** wrapper, Quarkus **4.0.1**, Bouncy Castle **1.87** (`bcpkix`, `bcutil`, and `bcprov`), and OpenSSL **3.5.9**. The build targets Java 21. The OpenSSL executable must support ML-KEM key generation. The standalone Java example needs a JDK provider that implements ML-KEM.

```sh
java -version
./mvnw -v
openssl version
./mvnw package
./scripts/prepare-lab.sh
run_export() { java -jar target/quarkus-app/quarkus-run.jar "$@"; }
```

The script creates a 25-byte CSV and two disposable key pairs under `lab/`, which is private to your user and ignored by Git. Run it again to reuse the same keys. If you move the CLI to a second machine, copy the entire `target/quarkus-app/` directory.

## Seal with RSA, then switch new writes to ML-KEM

```sh
export EXPORT_RECIPIENT_PUBLIC_KEY=lab/partner-rsa-public.pem
run_export seal --in lab/design.csv --out design.cms
run_export inspect --in design.cms
run_export open --in design.cms --key lab/partner-rsa-private.pem --out lab/first.csv
cmp lab/design.csv lab/first.csv
cp design.cms saved-before-migration.cms

export EXPORT_RECIPIENT_PUBLIC_KEY=lab/partner-mlkem-public.pem
run_export seal --in lab/design.csv --out design-pq.cms
run_export inspect --in design-pq.cms
run_export open --in design-pq.cms --key lab/partner-mlkem-private.pem --out lab/second.csv
cmp lab/design.csv lab/second.csv

run_export open --in saved-before-migration.cms --key lab/partner-rsa-private.pem --out lab/saved.csv
cmp lab/design.csv lab/saved.csv
```

Each `cmp` exits 0 silently when the files match. The first envelope declares RSA-OAEP with SHA-256, MGF1-SHA-256 and an empty label. The second declares one ML-KEM-768 recipient with HKDF-SHA-256 and AES-256 Key Wrap. The recipient ID is the lowercase hexadecimal SHA-256 digest of the DER SubjectPublicKeyInfo in the public PEM. Confirm the public key with the partner over a trusted channel before sending.

Only `seal` requires `export.recipient-public-key`, which can be set with the environment variable above. Supply a PEM `PUBLIC KEY` for sending and an unencrypted PKCS #8 `PRIVATE KEY` for receiving. `inspect` reads the header without a key. `open` selects the recipient algorithm from the file and authenticates the payload. A failed open leaves the destination untouched. Successful writes use a temporary file and an atomic move in the destination directory.

## Run the five packaged CLI tests

```sh
./mvnw verify
```

The integration tests start the packaged JAR in separate JVMs. They check an RSA round trip and an independent OpenSSL read, a single-recipient ML-KEM round trip, rejection of two wrong keys, recovery of a saved RSA export after switching the writer, and rejection of an altered GCM tag. The last test checks both a missing destination and an existing file. Failsafe writes its report to `target/failsafe-reports/`. The per-test commands, output, and process exit codes are in `target/acceptance/`.

To run a raw key agreement with the JDK's provider, use `java examples/KemCheck.java`. On the verified JDK it prints a 1,088-byte packet, a 32-byte shared secret, and `Secrets match: true`.

The CLI accepts plaintext up to 1 MiB and a single recipient matching one of the two profiles it writes. It authenticates the entire payload in memory before writing. Anyone with the public key can create a valid envelope for that recipient. Retain controlled access to each private key for as long as you need to open its files. When you finish this disposable lab, you can delete `lab/`, `design.cms`, `design-pq.cms`, and `saved-before-migration.cms` together.
