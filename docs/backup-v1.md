# My diary protected backups v1

In Settings, open Backups and select Set password. Use a unique passphrase
(12–256 UTF-16 code units). Save it separately along with the original PIN.
Verify a new backup before deleting any previous one. Restoring replaces
the current diary. Use Verify only to test a file without replacing it.

This opt-in setting covers new snapshots including scheduled backups. Legacy
.db files require only their original PIN. Changing the password or disabling
protection requires the current password and never rewrites existing backups.
Restoring on a fresh device does not enable protection for future backups.
Set a new password there. Sync and PDF/Markdown exports are separate.
The extension is specific to this app. Third-party .mydiary exports are unrelated.

## Binary encoding

The 51-byte header contains ASCII MYDIARY, version byte 1, 16 bytes of salt
(random at setup or password change), 19 bytes of fresh random stream nonce,
and the size of the inner SQLCipher file as unsigned big-endian u64.
The inner file is between 4096 bytes and 512 MiB inclusive.

Argon2id v19 derives 32 bytes from the exact UTF-8 password without normalization
with m=65536 KiB, t=3, p=1. RustCrypto STREAM-BE32 with XChaCha20-Poly1305
processes 256 KiB records, with a possibly shorter final record. Every record
authenticates the complete header as associated data and ends with a 16-byte tag.
The final record always uses the last flag, including at exact chunk boundaries.
An invalid length, version or tag aborts recovery before database replacement.

For scheduled backups, the device stores the salt and derived key encrypted
with an AES-GCM key from Android Keystore (alias diary.backups). Hardware
backing depends on the device. Access by the app while locked is intentional.
The backup password is never persisted by the app. Mutable password and key
buffers are cleared after use. Immutable Android UI strings, keyboard memory
and system or library copies cannot be guaranteed to be erased.
