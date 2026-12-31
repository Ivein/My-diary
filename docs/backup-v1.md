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
The inner file must be at least 4096 bytes. Starting with 2.8.0-beta2, the
512 MiB application cap is removed. Counters use 64-bit byte offsets, with
at most 2^32 − 1 records. Device storage and provider limits still apply.
Older versions cannot restore files above the old limit.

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

## Recovery and retention in beta2

If Android can no longer read the local backup profile, backup creation fails
closed. Unlock the diary and open Backups, confirm the diary PIN, then choose
a password for future files. Keep prior passwords to restore existing backups.

Restore checks the inner database before replacing live data. After closing Room,
the previous file is renamed in the same directory to diary.pending-restore.
Its presence means the replacement has not been committed. A zero-length
marker indicates a first install. The replacement is reopened before removing
the marker. If interrupted, the next session reverts to the previous database.
Use the original PIN after a rollback. Biometric and pattern login and automatic
backup schedules may need to be enabled again. Unfinished transfers must be
started again. Discard partial files created by an external storage provider.

Folder and WebDAV retention keeps the configured number of newest files plus
manual pins and the last backup successfully opened through Verify or Restore.
A transfer checksum alone does not qualify. When the backup password changes,
the last successful upload per destination is protected on the next cleanup.
These protections are local to the installation. They do not prevent deletion
by a user, another client or the storage provider.

## Moving to another phone in 2.8.0-beta4

On the old phone choose Settings → Backups → Move to another phone. Save a separate file, verify it with the original PIN and any backup password, then choose Send file. Confirm transfer completion in the receiving app.

On the new phone choose Restore from backup → Move from another phone. If a diary already exists, open the transfer guide in Backups and select This is the new phone. Compare the dates, active entries, drafts and photo counts. Counts cannot identify individual differences. Save current diary first cancels the pending restore and opens a file picker. Save to a different file, then select the original backup again for verification. Keep the old phone's diary until you have checked the restored entries and photos.
