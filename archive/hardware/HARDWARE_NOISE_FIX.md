# Fixing the hiss in the Spondon hardware

The hiss has two sources:

- **A. Wi-Fi noise.** Each Wi-Fi transmission pulls a burst of current. That shakes the 3.3 V supply the mic uses, and the radio signal can also leak into the ADC.
- **B. Amplifier and ADC noise.** The MAX4466 and the ESP32's built-in ADC make their own hiss, even in total silence.

The code now handles part of both (see the end of this file). The steps below fix the hardware side. Do them in order, and measure after each one.

---

## How to measure each fix (do this first)

1. Flash the new firmware. Connect the app.
2. Turn **Quiet recording** off, so Live Audio streams live and shows a **"Signal xx dB"** level.
3. Cover the mic, or hold the chest piece still in the air in a quiet room. Set the app gain slider to 0 dB.
4. Read the Signal level after a few seconds and write it down. This is the hiss level.
5. After each fix below, read it again the same way. Keep the gain screw where it is (except in step 1). Lower is better. 6 dB lower means the hiss is half as loud.

To hear how much Wi-Fi adds: with the mic covered, make one recording with **Quiet recording** on and one with it off, then play both from the Library and compare them by ear and in the spectrogram report.

---

## Step 1. Set the MAX4466 gain screw (free, 2 minutes)

The small screw on the MAX4466 board sets its gain (25× to 125×). If it is turned all the way up, the mic's own noise is amplified the most, and loud sounds clip.

1. Put the app's gain slider at **0 dB**.
2. Press the chestpiece on your chest and breathe deeply. Watch the waveform.
3. Turn the screw until deep breaths fill about **one third to one half** of the graph height. They must not touch the top.
4. Do not touch the screw again. Read the hiss level again (see above).

## Step 2. Clean power for the mic (about 20 taka)

Today the mic takes 3.3 V straight from the ESP32 board, so it shares that supply with the Wi-Fi radio. Add a small filter:

```
ESP32 3V3 ──[ 100 Ω ]──┬──────────┬──── MAX4466 VCC
                       │          │
                    100 µF      100 nF
                    (+ up)     ceramic
                       │          │
ESP32 GND ─────────────┴──────────┴──── MAX4466 GND
```

- Put both capacitors right at the MAX4466 pins.
- Mind the polarity of the 100 µF: the long leg (+) goes to VCC.
- 100 Ω drops only about 0.03 V, because the mic draws less than 0.5 mA.

**Better (optional, about 40 taka):** power the mic from its own small 3.3 V regulator (for example MCP1700-3302 or HT7333) fed from the LM2596's 5 V output, with 1 µF on its input and output. Then the mic doesn't share a regulator with the Wi-Fi radio at all.

## Step 3. Filter the mic output (about 5 taka)

Noise above 8 kHz can fold down into the audio band and add to the hiss. A resistor and a capacitor block it:

```
MAX4466 OUT ──[ 1 kΩ ]──┬──── ESP32 GPIO 4
                        │
                      47 nF
                        │
ESP32 GND ──────────────┘
```

This lets everything up to about 3.4 kHz through. Lung sounds are below 2 kHz.

## Step 4. Calm the LM2596 (about 20 taka)

The LM2596 switches at 150 kHz and leaves a small ripple on its output. Its coil also gives off a magnetic field.

- Add a **470 µF** electrolytic and a **100 nF** ceramic capacitor across the 5 V wires right where they enter the ESP32 board.
- Set the LM2596 output to **5.0 V** with its screw, measured with a multimeter. Feed the ESP32's **5V/VIN** pin, not the 3V3 pin.
- Keep the mic board and its wire at least **3 cm** from the LM2596 coil (the big round "470" part).

## Step 5. Wiring and ground (free)

- Keep the mic wires short, under 10 cm if you can.
- Twist the mic OUT wire with its GND wire. That cancels picked-up noise.
- Connect the mic GND to the ESP32 GND pin **nearest to GPIO 4**. Don't chain it through the LM2596 or the charger.
- Battery, charger and LM2596 grounds meet at **one point**, then one wire goes to the ESP32. This is called a star ground.
- Keep the mic and its wires away from the ESP32's antenna end (the end with the zig-zag trace or the small metal can).
- GPIO 4 is on ADC1, which is correct: ADC2 can't be used while Wi-Fi is on. Leave it there.

## Step 6. Acoustic seal (free)

Hiss sounds louder when the lung sound is weak.

- The stethoscope tube must fit the mic capsule with **no air gap**. Seal it with hot glue, putty or a short piece of tight silicone tube.
- Hold the mic board on soft foam, so knocks on the case don't reach the mic.

## Step 7. Check the battery and charger (safety)

Your report says two 3.7 V cells **in series** (7.4 V). Check that the CA-033-T module is made for **2 cells (8.4 V)**. A 1-cell charger on two cells in series is a fire risk. If yours is a 1-cell charger, connect the cells **in parallel** (3.7 V). The LM2596 then can't be used, because it needs at least about 1.5 V more input than output. Use a small boost converter to 5 V instead, or feed the 3V3 pin from a low-dropout regulator.

## Step 8 (optional, costs money). Digital microphone

If steps 1 to 6 still leave too much hiss, replace the MAX4466 with an **INMP441** I2S digital microphone (about 250 to 350 taka). It turns sound into numbers inside the mic, so the noisy ESP32 ADC isn't used at all. The firmware would need a small change to read I2S instead of the ADC. Avoid the MAX9814: its automatic gain makes the hiss rise during breath pauses.

---

## What the code now does

**Firmware** (`firmware/spondon_esp32s3_stethoscope/`, not yet compiled or flashed):
- **Quiet recording.** The ESP32 records into memory while it sends nothing, with Wi-Fi at its lowest power. When the recording ends, it sends everything at once. This removes most of the Wi-Fi noise (source A).
  - 20 s needs 640 KB. Boards with PSRAM (chip marked N8R2, N16R8, and so on) can hold up to 30 s.
  - Boards without PSRAM hold about 6 to 8 s, and the app shows the real length.
  - `http://192.168.4.1/status` shows `"psram":true` or `false`.
- **Less ADC noise:** 4 readings averaged per sample, so less ADC hiss.
- **DC remover fixed:** it no longer cuts the breath sound below 160 Hz.
- **Lower Wi-Fi power and larger packets** in live mode.

**App:**
- **Quiet recording switch** (on the recording card, on by default). It records with Wi-Fi silent, without a live waveform. Turn it off to see the live waveform while you place the chestpiece.
- **AI noise removal** (retrained U-Net, then a limit to the lung band of 70 Hz to 2.5 kHz) removes the steady hiss that is left (source B).
- **Signal level readout** in live mode, to measure each hardware fix.

The old working firmware is in `firmware/spondon_esp32s3_stethoscope_original/`, in case the new one gives trouble.
