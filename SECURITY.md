# Security

Unlock and Restore require explicit confirmation and a working su grant with actual UID 0. Root commands are represented by a fixed command type. Only the two OTA properties can be written. Each invoked write, sync, updater stop and reboot checks UID 0 in its own shell. A saved original is required before unlock writes. A failed unlock attempts a verified rollback and keeps the backup if recovery is needed.

Import requires a bounded JSON object with a fixed schema and validated property tokens. It cannot provide commands. Backups must match model, codename and firmware. Restore is a separate confirmation.

The app does not flash partitions, disable security controls, alter SIM Lock, replace firmware or acquire root. No background root modules or rootless mechanisms are included. Keep a copy of the JSON backup before operations that erase app data.

Report security issues privately via SonyDev's website. Include a short reproduction with synthetic diagnostic data and avoid publishing backup files containing information you want to keep private.
