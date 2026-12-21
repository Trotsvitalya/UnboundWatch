# Blackview X20 watch faces

## Evidence from the provided Iowofit app data

The X20 row in the support table records catalogue template `88`. The X20 photo layout row records a 466 × 466 display image and a 280 × 280 thumbnail. Blackview independently publishes the 466 × 466 screen resolution. [Blackview X20 specifications](https://www.blackview.hk/products/item/x20)

The cache contains seven 466 × 466 PNG previews under `files/crrepa/band/watchface/X20`. The general `files/crrepa/band/wf` folder contains nine BIN files, eight of them distinct by byte content. All nine have two little-endian 280 values at offsets 8 and 10. Several header variants appear in the same folder. A header dimension describes a field in the file. It cannot establish the target model, the size of the full watch face, or installation compatibility.

The database has conflicting platform labels on rows named X20. The hardware profile and upload path must be verified for the connected device. The [manufacturer page](https://www.blackview.hk/products/item/x20) lists ATS3085L. The companion library dispatches watch face file transfers through separate routines for its default, SiFli, JieLi/Bluetrum and HiSilicon profiles. The dump also contains an X20 advertisement identifying hardware variant `J6O` and platform 6 (JieLi). Its scan address differs from the address previously reported for the watch. The app checks the connected watch for itself. The X20 configuration table associates `J6O`, `JL6`, `JH7`, `J4B`, `VTI`, and `74J` with the JieLi path.

## Selecting an installed face

These commands follow the behavior traced in the companion library. Hardware confirmation on the Blackview X20 remains pending.

| Command | Purpose |
| --- | --- |
| `A6 01` | Request installed slots. Each four-byte record starts with a slot index. |
| `29` | Read the active slot. The reply returns the slot in its first payload byte. |
| `19 <slot>` | Activate a slot. The app allows only indices reported by the watch during the current connection. |
| `84` | Request the legacy catalogue template IDs. |
| `B4 10` | Request JieLi watch face support. The reply contains the active face ID, the maximum package size, and the supported templates. |

In **Watch → Watch faces**, read the slots, select one and confirm. UnboundWatch sends a separate read after the selection. It displays the device response or indicates that the change could not be confirmed. Slot indices and catalogue face IDs have separate meanings.

## Catalogue and local files

Iowofit uses MoYoung’s `api-cdn.moyoung.com` for the store. On the JieLi path, `GET /faces/new/tag-face-list` returns categories with example faces, `GET /faces/new/face-list` requests a list for a category ID, and `GET /faces/new/face-detail` returns `preview` and `file` links for a face ID. The app downloads the BIN from the returned `file` URL and caches it as `<face-id>.bin` for that flow. The `face-download` POST reports a download. It does not serve the package.

A read-only check with template `88` and firmware `MOY-J602-2.0.0` returned six categories from the newer endpoint. The old `/faces/v3/list` endpoint still returned `empty face` for the same firmware and template. Face ID `627` is Green Time. Its official `file` link points to `qn-hscdn2.moyoung.com`, and the 90,708 downloaded bytes exactly matched the cached `627.bin`. The requests used no device address or app account.

UnboundWatch 0.3.6 uses the category endpoint for the X20. It requests the catalogue capability versions from the connected watch through `BA 02` when controls are available. For previewing without a reply, it uses the public catalogue values 0/0 that returned results during testing. Since 0.3.7 you can select a catalogue card and download its BIN in the app. UnboundWatch retrieves the file link for the selected face through the official detail endpoint. The signed link is followed over HTTPS to a MoYoung or CRREPA host. The app bounds the file size and validates the package before exposing the install action. A downloaded package stays in memory while its details are open.

Open **Local watch face files** to browse up to 12 images or inspect a local BIN. The eight distinct cached BINs have matching 280 × 280 thumbnail and 466 × 466 background scanline tables. The importer checks those two tables, expected header fields and bounds. It accepts a file up to 1 MiB and sends its bytes unchanged. The importer does not verify who made a file. Use a package from your X20 cache.

## Installing a face

1. Go to **Watch → Watch faces → MoYoung catalogue**, select a face and tap **Download watch face**. To use your own copy, choose **Local watch face files → Inspect BIN header** instead.
2. Connect the X20 and enable watch controls. The app shows the blocking condition if the install action is unavailable.
3. Select **Install BIN on watch** and confirm. Keep the watch nearby and the app open. The watch may replace a previously downloaded face.
4. On the supported JieLi X20 revision, the app registers and activates the selected catalogue face, then checks the watch’s replies. When using a local BIN, check the installed faces list after the transfer.

## Building a photo face

From 0.3.18, open the MoYoung catalogue to browse all available X20 categories and search the combined list by name or exact face ID. After downloading a supported catalogue BIN or inspecting a local one, tap **Open as template**. The studio imports the 466 × 466 background from the package. Clock position, color and live fields use the X20 photo layout. The downloaded BIN remains available for regular installation.

Open **Watch → Watch faces → Photo face builder**. Choose a gallery image or a preset under **Background**. Under **Composition**, drag the background, adjust the zoom, rotate it by 90 degrees, or set a color ring. Under **Text**, set the clock position and color. The two optional fields can show the date, sleep, heart rate or steps. Shading and the color ring are rendered into the image that the watch receives. The watch draws its own clock and live fields. Tap **Install on X20** below the editor when the watch is ready.

The [Alpine lake preset](../app/src/main/res/drawable-nodpi/dial_alpine.webp) was created for UnboundWatch with ImageGen. The prompt requested a photorealistic square photograph of a snow-dusted mountain reflected in a still lake at blue hour, with conifers, mauve clouds and evenly toned foreground water for the clock. It specified a circular crop and asked for an image with no text or frame.

The X20 configuration saved by Iowofit identifies the first of seven built-in faces as editable. Its saved layout records a 466 × 466 background, a 280 × 280 thumbnail and the original RGB565 format. UnboundWatch requires a fresh `39` reply matching this format before changing the layout with `38`. It sends the cropped background and thumbnail as big-endian RGB565 over the `6E` photo transfer and acknowledges the file after the watch’s CRC matches. It then activates slot 1 and verifies the active slot and layout. If a transfer stops before checksum acknowledgement and the connection is still open, it restores the prior layout.

Photo selection and encoding run on the phone. The original photograph stays in the user’s gallery, and its temporary bitmap and transfer payload live in memory. The user confirmed catalogue and photo installation on an X20.

The editor previews animated GIFs up to 1024 × 1024 pixels and 8 MiB. Pause playback to select the displayed frame or scrub the frame slider. UnboundWatch encodes the selected frame using the X20’s single-image transfer format. The cached J6O configuration identifies the editable photo slot and contains no video slot. JieLi’s newer dynamic album and video modes require explicit support from the watch. [JieLi custom dial documentation](https://doc.zh-jieli.com/Apps/Android/health/en-us/master/Development/function/custom_dial_func.html)

The app requires the reported firmware `MOY-J602-2.0.0` or its `J6O2` spelling, a modern MoYoung link and a writable FEE6 characteristic. You can use the X20 catalogue settings independently of the connection. Manually entered catalogue firmware does not authorize an install. The driver starts with `BA 00`. It accepts a board record for JieLi and the supported X20 variant codes listed above. A physical X20 using MOYOUNG-V2 instead reported a block size of 10,240 bytes in a `BA 01` reply to that first query. Before 0.3.8 that reply was ignored, leaving preflight to time out before any file bytes were sent. The driver now accepts the block size from that reply on the eligible firmware and link. A later X20 diagnostic showed a valid `84` frame with zero payload bytes. Iowofit requests support through several commands, including `B4 10` for JieLi. When `84` returns no templates, UnboundWatch 0.3.9 requests `B4 10`. It reads the four-byte little-endian size limit and the template IDs from that reply. The watch must confirm template `88` through one of these two commands before UnboundWatch announces the file. The driver also rejects files larger than a positive limit reported by the watch. If the board response did not supply a block size, the driver queries it with `BA 01` after the template check.

The transfer follows the block requests from the watch. The control messages go through FEE2, the requested data blocks go through FEE6, and replies arrive through FEE3. Data writes use the negotiated size. The stock Android sender continues 20 ms after the preceding write callback. UnboundWatch 0.3.10 applies the same interval for file data, including when a device notification wakes the queue. It also reads the first two bytes of a block request when extra metadata is present, matching the companion parser. The app checks the file CRC before acknowledging transfer completion and waits for the watch’s installation reply. The diagnostic log distinguishes a prematurely completed transfer, a checksum mismatch, an invalid or repeated block request, and explicit installation rejection. It reports the file bytes accepted by Android, which does not establish that the watch committed them. When the connection is lost after the final acknowledgement, the app reports that installation is unconfirmed. There is no automatic retry after a disconnect.

On the X20 with firmware `MOY-J6O2-2.0.0`, revision `JLQFNIPC1.0` and the MOYOUNG-V2 link, the terminal checksum arrived in big-endian byte order in two complete file transfers. Since 0.3.11, UnboundWatch reads that field in the observed order when the connected watch reports those versions. It acknowledges the file only after all bytes have been served and the CRC matches.

The Iowofit JieLi catalogue flow waits about one second after writing the CRC acknowledgement, sends `B4 11` with the four-byte little-endian catalogue ID, and then selects the downloaded face. The saved J6O configuration defines seven built-in faces and one catalogue slot, which the companion selects with `19 08`. Since 0.3.13 UnboundWatch follows this sequence when the catalogue supplies an ID and the connected X20 reports the matching firmware, revision, link and JieLi support response. It checks slot 8 using `29` and reads the registered ID using `B4 10`. A `B4 02` rejection still ends the attempt. Local files have no catalogue ID and retain the existing `B4 02` confirmation flow.

[DaFup](https://github.com/VicGuy/DaFup) and the [Gadgetbridge MoYoung notes](https://gadgetbridge.org/internals/specifics/moyoung-protocol/) independently document watch face transfers in this protocol family. The X20-specific preflight and installation acknowledgement come from the companion app and local device data. Tests replay synthetic responses. All nine cached files also passed an offline replay that reconstructed their original bytes. A live installation on the user’s watch remains to be verified.
