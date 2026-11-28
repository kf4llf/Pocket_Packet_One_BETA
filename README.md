### 📻 Pocket Packet One
### *The Ultimate Mobile AX.25 TNC2 & QTTerm Packet Radio Terminal for Android*

**Pocket Packet 1** is a modern, high-performance mobile amateur radio packet terminal for Android. Engineered for ham radio operators, emergency communicators (ARES/RACES), and field operators, Pocket Packet 1 turns your Android phone or tablet into a full-featured AX.25 software terminal modem and network node client.

---

### 🌟 Key Features & Highlights

* **Dual Operating Modes**:
  * **TNC2 Software Emulator Mode**: Built on TAPR AX.25 v2.0 & v2.2 specifications (Modulo-8 & Modulo-128) with sliding window flow control ($k=1..7$) and stop-and-wait packet reliability.
  * **QTTerm TCP Terminal Mode**: Directly streams ASCII terminal data to and from BPQ / QtTermTCP node gateways over TCP socket connections with username and password authentication.

* **Universal Hardware & Interface Support**:
  * 📶 **Bluetooth Classic (SPP)**: Seamless connection to wireless TNCs including Mobilinkd TNC2 / TNC3 / TNC4, MicroModem, and Bluetooth KISS adapters.
  * 🔌 **USB OTG Serial**: Plug-and-play support for FTDI, CP210x, CH340, and Prolific hardware TNCs and serial modems.
  * 🌐 **TCP/IP KISS**: Direct network socket connection to Dire Wolf, LinBPQ, and network-attached TNCs.
  * 🔊 **SoundModem Audio DSP**: Software AFSK 1200-baud audio modem using the internal microphone/speaker or external USB soundcards (SignaLink USB, DigiRig, Master3).
  * ⚡ **VARA FM Ready**: SoundModem configuration panel ready for VARA FM wideband narrow/wide modes.

* **Full TAPR TNC2 Command Set**:
  * Command interpreter with shortest-unique-abbreviation support for classic TNC2 commands: `MYCALL`, `MYALIAS`, `PACLEN`, `MAXFRAME`, `FRACK`, `RETRY`, `TXDELAY`, `PERSIST`, `SLOTTIME`, `MHEARD`, `BEACON`, and `PRESET 1200/9600`.

* **BPQ / QtTermTCP Packet Monitor Suite**:
  * Live color-coded over-the-air packet monitoring (Red for transmitted packets, Green for received packets).
  * Granular monitor filters for Unnumbered Information (`UI`) frames, Supervisory (`RR`/`REJ`) frames, and NetROM `NODES` broadcast filtering.

* **Customizable Quick-Action Macro Toolbar**:
  * One-tap macro buttons (`NODES`, `ROUTES`, `MHEARD`, `INFO`, `BEACON`, `CQ`, `73`) with tap-and-hold editing to customize your field commands.

* **Built-in First-Time Setup Wizard & Help Guide**:
  * Guided onboarding wizard for callsign setup, baud rate presets, and preferred hardware connections.
  * Interactive `?` help bubbles next to every single TNC parameter providing descriptions and recommended settings for 1200bd, 9600bd, and NetROM packet operation.

* **Cybernetic Visual Design**:
  * Deep Navy Slate background (`#0D1520`) with Electric Cyan (`#00E5FF`) and Neon Amber (`#FF6D00`) radio accents matching the custom emblem, paired with a classic retro green-on-black terminal display.

---

### 📋 Technical Specifications
* **Protocol Standards**: AX.25 v2.0 / v2.2 Link Layer, KISS Protocol (KA9Q / K3YG), NetROM / BPQ Network Layer.
* **Audio Modem**: Bell 202 AFSK 1200-baud (1200 Hz Mark / 2200 Hz Space).
* **System Requirements**: Android 8.0 (API 26) or higher.
* **Open-Source Attribution**: Acknowledges and honors pioneering contributions from John Wiseman (G8BPQ - QtTermTCP/LinBPQ), John Langner (WB2OSZ - Dire Wolf), Andrei Kopanchuk (UZ7HO - SoundModem), and TAPR.
