# Blackview X20 watch faces

## Evidence from the provided Iowofit app data

The X20 row in the support table records catalogue template `88`. The X20 photo layout row records a 466 × 466 display image and a 280 × 280 thumbnail. Blackview independently publishes the 466 × 466 screen resolution. [Blackview X20 specifications](https://www.blackview.hk/products/item/x20)

The cache contains seven 466 × 466 PNG previews under `files/crrepa/band/watchface/X20`. The general `files/crrepa/band/wf` folder contains nine BIN files, eight of them distinct by byte content. All nine have two little-endian 280 values at offsets 8 and 10. Several header variants appear in the same folder. A header dimension describes a field in the file. It cannot establish the target model, the size of the full watch face, or installation compatibility.

The database has conflicting platform labels on rows named X20. The hardware profile and upload path must be verified for the connected device. The [manufacturer page](https://www.blackview.hk/products/item/x20) lists ATS3085L. The companion library dispatches watch face file transfers through separate routines for its default, SiFli, JieLi/Bluetrum and HiSilicon profiles. The dump alone does not identify which route the watch actually used.

## Selecting an installed face

These commands follow the behavior traced in the companion library. Hardware confirmation on the Blackview X20 remains pending.

| Command | Purpose |
| --- | --- |
| `A6 01` | Request installed slots. Each four-byte record starts with a slot index. |
| `29` | Read the active slot. The reply returns the slot in its first payload byte. |
| `19 <slot>` | Activate a slot. The app allows only indices reported by the watch during the current connection. |
| `84` | Request catalogue template IDs. These IDs are used for catalogue filtering. |

In **Watch → Watch faces**, read the slots, select one and confirm. UnboundWatch sends a separate read after the selection. It displays the device response or indicates that the change could not be confirmed. Slot indices and catalogue face IDs have separate meanings.

## Catalogue and local files

The watch face catalogue request uses the template and firmware version. A read-only check on MoYoung with template `88` and `MOY-J602-2.0.0` returned an empty category list and no faces. The request used no device address or app account. Availability may change.

Open **Local watch face files** to browse up to 12 images selected through Android’s file picker or to inspect the first 12 bytes of a BIN header. User-provided previews and packages stay outside the repository. The app previews photos and can select an installed slot. Transferring a new package or writing a photo face still requires identifying a supported upload path and verifying the install response on the X20.
