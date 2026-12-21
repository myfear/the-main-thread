# Field-level encryption with Budibase and Quarkus

[How to encrypt sensitive fields in a no-code app with Budibase and Quarkus](https://www.the-main-thread.com/p/no-code-field-encryption-budibase-quarkus)

Register a synthetic vendor in a Budibase form, inspect the row in PostgreSQL, and retrieve the original IBAN and tax ID with a separate finance account. The form uses native Budibase controls and REST queries. Java 25 and Quarkus handle encryption and authorization.

Use only invented data. The browser, Budibase and Quarkus all handle plaintext during submission. This local lab uses HTTP, a public demo credential for procurement and a single encryption key. It demonstrates protection of the two database columns, including in a database-only backup. Anyone who controls the application host can also obtain the key.

## Start the lab

Use JDK 25, OpenSSL, a running Podman engine and a Compose provider. Run the commands from this directory. The lab uses ports 10000 and 8098 on the loopback interface and the subnet `192.168.248.0/28`. On macOS, start your Podman machine before continuing.

1. Package the application and run the four tests. [Quarkus Dev Services](https://quarkus.io/guides/databases-dev-services) starts a separate PostgreSQL database for them. Leave external Quarkus datasource settings unset because the tests recreate their schema.

   ```sh
   ./mvnw verify
   ```

2. Create the local keys and passwords once. Preserve this file across restarts. A new key cannot decrypt existing vendors.

   ```sh
   if [ ! -e .env ]; then
     (umask 077
      printf 'FIELD_KEY=%s\n' "$(openssl rand -base64 32)"
      printf 'FINANCE_PASSWORD=%s\n' "$(openssl rand -hex 16)"
      printf 'DB_PASSWORD=%s\n' "$(openssl rand -hex 16)") > .env
   fi
   podman compose up -d
   ```

3. Open [Budibase](http://127.0.0.1:10000/) and create a local administrator on first use. A 502 during startup can mean the builder is still starting. Allow a few minutes, then refresh.

4. In the **empty default workspace**, choose **Settings → General → Import workspace**. Select [vendors.tar.gz](budibase/vendors.tar.gz) and click **Update**. This replaces the workspace contents. Never use a workspace that already contains work you need.

5. Return to **Home**, open **Vendors**, and choose **Preview**. Enter the following sample, then click **Register vendor**.

   | Field | Example |
   | --- | --- |
   | Company | Acme Industries |
   | Country code | DE |
   | IBAN | DE89370400440532013000 |
   | Tax ID | TEST-12345 |

   Look for **Vendor registered** and a new row ending in **•••• 3000**. Repeat with the same banking details and a different company. The application checks the format of the inputs only. It does not validate IBAN checksums or tax registrations.

## Check the stored values

Read the two newest rows directly. Neither the Budibase user nor the Quarkus API is involved in this query.

```sh
podman compose exec -T db psql -U vendor -d vendors -x -c \
  'SELECT * FROM vendor ORDER BY created DESC LIMIT 2'
```

Both encrypted columns start with `v1:`. Each pair should differ even when you used identical inputs. The company, country, UUID, creation time and last four IBAN characters remain readable. The application keeps the suffix so the list can display it without decrypting an IBAN.

Retrieve the newest vendor ID and try the same read with both accounts. Use a shell in which you trust the local `.env` file you generated.

```sh
. ./.env
id=$(podman compose exec -T db psql -U vendor -d vendors -Atc \
  'SELECT id FROM vendor ORDER BY created DESC LIMIT 1')
url="http://127.0.0.1:8098/vendors/$id/banking"
curl -i -u procurement:local-demo "$url"
curl -i -u "finance:$FINANCE_PASSWORD" "$url"
```

Procurement gets HTTP 403. Finance gets HTTP 200 with the full IBAN and tax ID. An unauthenticated request gets HTTP 401. Keep finance credentials out of Budibase.

## Follow the request

- The form validates the inputs and runs **Register vendor**. The query calls `POST /vendors` at `http://api:8080` from the Budibase container using the shared procurement identity. The export includes that demo credential. No user identity is forwarded.
- [VendorResource](src/main/java/com/themainthread/VendorResource.java) allocates a UUID before encryption and persists a [Vendor](src/main/java/com/themainthread/Vendor.java) with Hibernate ORM with Panache. Both the creation response and `GET /vendors` expose summaries. The list returns the newest 50 rows.
- [FieldCipher](src/main/java/com/themainthread/FieldCipher.java) uses AES-256-GCM with a fresh 12-byte nonce per field. Each envelope contains the version prefix and Base64 of the nonce, ciphertext and 16-byte tag. Authenticated data includes the version, vendor ID and field name. Copying ciphertext between fields or vendors causes authentication to fail.
- Only `GET /vendors/{id}/banking` decrypts. Quarkus checks the finance role before invoking the method. The response sets `Cache-Control: no-store`.

For deployment beyond this lab, use TLS and individual identities, restrict access to logs and backups, and plan managed key storage and rotation before storing durable data. The version prefix alone does not rotate keys.

## Stop and restart

```sh
podman compose down
podman compose up -d
```

The named volumes preserve the workspace and database. Keep the same `.env` file and do not reimport the workspace after restarting.

## Local container details

The [Compose file](compose.yaml) keeps PostgreSQL off the Budibase network. Budibase blocks private REST destinations by default. Its self-hosted `BLACKLIST_IPS` setting replaces the built-in list. This configuration preserves those private ranges except for the API's fixed address, `192.168.248.2`. If that subnet conflicts with a local route, choose another subnet and update both the static addresses and the exclusion together.

The pinned Budibase image uses a bundled LiteLLM service during workspace imports, even without AI queries. On ARM64, PM2 passed a closed IPC descriptor to Prisma's Node process. The [Node launcher](budibase/node) discards the stale reference before invoking the image's own Node binary. Keep its executable bit when copying the project. UTF-8 is set explicitly for the image's internal metadata database.

The workspace archive contains only Budibase's `db.txt` definitions. It uses the client provided by the pinned container. To inspect the form and query bindings, run `tar -xOf budibase/vendors.tar.gz db.txt`. The two REST queries use [Budibase bindings](https://docs.budibase.com/docs/rest-bindings). Avoid using real identifiers in the builder's test values or query previews.
