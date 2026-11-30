// Checks that the updater signature a build produced was made by the key this
// app trusts.
//
// The release job already refuses to publish without a `.sig`, but a signature
// from the *wrong* key looks identical from the outside: a file, four lines,
// valid base64. The failure it causes is invisible until an installed copy
// downloads an update and refuses it, on someone else's machine, after the
// release is already out. So the check happens here, where it can name the
// mismatch.
//
// Node's own crypto is enough: minisign is Ed25519, and Tauri always uses the
// prehashed variant (`ED`), which signs the Blake2b-512 digest of the file
// rather than the file itself.
//
// Usage: node scripts/verify-update-signature.mjs <bundle-dir>
import { readFileSync, readdirSync, existsSync } from "node:fs";
import { createHash, createPublicKey, verify } from "node:crypto";
import { join, dirname } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, "..");
const bundleDir = process.argv[2] ?? join(root, "src-tauri/target/release/bundle/nsis");

/** Pull the base64 key out of `tauri.conf.json`, which is where the app reads it. */
function trustedKey() {
  const conf = JSON.parse(readFileSync(join(root, "src-tauri/tauri.conf.json"), "utf8"));
  const pubkey = conf?.plugins?.updater?.pubkey;
  if (typeof pubkey !== "string" || pubkey.length === 0) {
    throw new Error("tauri.conf.json has no plugins.updater.pubkey");
  }
  // The packet is `Ed` + 8-byte key id + 32-byte public key.
  const packet = Buffer.from(pubkey, "base64");
  const decoded = packet.toString("latin1");
  const body = Buffer.from(decoded.trim().split("\n")[1], "base64");
  return { algorithm: body.subarray(0, 2).toString("ascii"), keyId: body.subarray(2, 10), key: body.subarray(10, 42) };
}

/** The first `*-setup.exe` and its `.sig`, or nothing. */
function findInstaller() {
  if (!existsSync(bundleDir)) return null;
  const exe = readdirSync(bundleDir).find((name) => name.endsWith("-setup.exe"));
  if (!exe) return null;
  const sig = `${exe}.sig`;
  if (!existsSync(join(bundleDir, sig))) return null;
  return { exe: join(bundleDir, exe), sig: join(bundleDir, sig) };
}

function main() {
  const trusted = trustedKey();
  const found = findInstaller();
  if (!found) {
    console.error(`no *-setup.exe and .sig in ${bundleDir}`);
    process.exit(1);
  }

  const sigText = Buffer.from(readFileSync(found.sig, "utf8").trim(), "base64").toString("utf8");
  const lines = sigText.trim().split("\n");
  if (lines.length < 2) {
    console.error("the .sig file is not a minisign signature");
    process.exit(1);
  }
  const packet = Buffer.from(lines[1], "base64");
  const algorithm = packet.subarray(0, 2).toString("ascii");
  const keyId = packet.subarray(2, 10);
  const signature = packet.subarray(10, 74);

  // The key packet is always `Ed`; the *signature* carries `ED` when prehashed,
  // so the two are not comparable and the key id is the identity test.
  if (!keyId.equals(trusted.keyId)) {
    console.error(
      "the update was signed by a different key than the one in tauri.conf.json.\n" +
        `  trusted:  ${trusted.keyId.toString("hex")}\n` +
        `  signature: ${keyId.toString("hex")}\n` +
        "An installed Flit would download this release and refuse to install it.",
    );
    process.exit(1);
  }

  const publicKey = createPublicKey({
    key: Buffer.concat([Buffer.from("302a300506032b6570032100", "hex"), trusted.key]),
    format: "der",
    type: "spki",
  });
  const data = readFileSync(found.exe);
  const message = algorithm === "ED" ? createHash("blake2b512").update(data).digest() : data;
  if (!verify(null, message, publicKey, signature)) {
    console.error("the signature does not match the installer bytes");
    process.exit(1);
  }

  console.log(`update signature verified: ${found.exe} against key ${trusted.keyId.toString("hex")}`);
}

main();
