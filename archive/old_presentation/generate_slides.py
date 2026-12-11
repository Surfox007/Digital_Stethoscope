import os
from pptx import Presentation
from pptx.util import Inches, Pt
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE
from PIL import Image

DIAG_DIR = r"D:\SpondonApp\report\diagrams"
OUT_PPTX = r"D:\SpondonApp\report\ppt\Spondon_Presentation.pptx"
os.makedirs(os.path.dirname(OUT_PPTX), exist_ok=True)

# Color Palette (White Background + Clinical Green & Slate)
WHITE = RGBColor(255, 255, 255)
DARK = RGBColor(15, 23, 42)        # #0F172A
SLATE = RGBColor(71, 85, 105)      # #475569
GREEN = RGBColor(21, 128, 61)      # #15803D
GREEN_SOFT = RGBColor(240, 253, 244)
CARD_BG = RGBColor(248, 250, 252)  # #F8FAFC
BORDER = RGBColor(226, 232, 240)   # #E2E8F0
AMBER_BG = RGBColor(255, 251, 235)
AMBER_EC = RGBColor(217, 119, 6)

prs = Presentation()
prs.slide_width = Inches(13.333)
prs.slide_height = Inches(7.5)
BLANK_LAYOUT = prs.slide_layouts[6]


def set_white_bg(slide):
    bg = slide.background
    fill = bg.fill
    fill.solid()
    fill.fore_color.rgb = WHITE


def add_header(slide, title, subtitle="", slide_num=None):
    set_white_bg(slide)
    # Top thin green accent bar
    bar = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0), Inches(0), Inches(13.333), Inches(0.08))
    bar.fill.solid()
    bar.fill.fore_color.rgb = GREEN
    bar.line.fill.background()

    # Title
    tb = slide.shapes.add_textbox(Inches(0.55), Inches(0.24), Inches(11.5), Inches(0.55))
    tf = tb.text_frame
    tf.word_wrap = True
    tf.margin_left = tf.margin_top = tf.margin_right = tf.margin_bottom = 0
    p = tf.paragraphs[0]
    p.text = title
    p.font.name = "Calibri"
    p.font.size = Pt(26)
    p.font.bold = True
    p.font.color.rgb = DARK

    if subtitle:
        sb = slide.shapes.add_textbox(Inches(0.55), Inches(0.76), Inches(11.5), Inches(0.32))
        stf = sb.text_frame
        stf.word_wrap = True
        stf.margin_left = stf.margin_top = stf.margin_right = stf.margin_bottom = 0
        sp = stf.paragraphs[0]
        sp.text = subtitle
        sp.font.name = "Calibri"
        sp.font.size = Pt(13)
        sp.font.color.rgb = SLATE

    # Subtle divider line
    line = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.55), Inches(1.12), Inches(12.23), Inches(0.015))
    line.fill.solid()
    line.fill.fore_color.rgb = BORDER
    line.line.fill.background()

    # Footer
    if slide_num is not None:
        fb = slide.shapes.add_textbox(Inches(0.55), Inches(7.12), Inches(10.0), Inches(0.28))
        ftf = fb.text_frame
        fp = ftf.paragraphs[0]
        fp.text = "CSE 3200: System Development Project  |  SPONDON — Wireless AI Lung Sound Stethoscope"
        fp.font.name = "Calibri"
        fp.font.size = Pt(10)
        fp.font.color.rgb = SLATE

        nb = slide.shapes.add_textbox(Inches(12.0), Inches(7.12), Inches(0.78), Inches(0.28))
        ntf = nb.text_frame
        np_ = ntf.paragraphs[0]
        np_.text = str(slide_num)
        np_.alignment = PP_ALIGN.RIGHT
        np_.font.name = "Calibri"
        np_.font.size = Pt(10.5)
        np_.font.bold = True
        np_.font.color.rgb = GREEN


def add_card(slide, x, y, w, h, title, bullets=None, fc=CARD_BG, ec=BORDER, title_color=DARK, title_size=14, body_size=12):
    card = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(h))
    card.adjustments[0] = 0.04
    card.fill.solid()
    card.fill.fore_color.rgb = fc
    card.line.color.rgb = ec
    card.line.width = Pt(1.0)

    tb = slide.shapes.add_textbox(Inches(x + 0.16), Inches(y + 0.12), Inches(w - 0.32), Inches(h - 0.22))
    tf = tb.text_frame
    tf.word_wrap = True
    tf.margin_left = tf.margin_top = tf.margin_right = tf.margin_bottom = 0

    p = tf.paragraphs[0]
    p.text = title
    p.font.name = "Calibri"
    p.font.size = Pt(title_size)
    p.font.bold = True
    p.font.color.rgb = title_color
    p.space_after = Pt(4)

    if bullets:
        for b in bullets:
            bp = tf.add_paragraph()
            bp.text = "•  " + b
            bp.font.name = "Calibri"
            bp.font.size = Pt(body_size)
            bp.font.color.rgb = DARK
            bp.space_after = Pt(3)


def add_kpi_card(slide, x, y, w, h, value, label, fc=GREEN_SOFT, ec=GREEN):
    card = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(h))
    card.adjustments[0] = 0.08
    card.fill.solid()
    card.fill.fore_color.rgb = fc
    card.line.color.rgb = ec
    card.line.width = Pt(1.2)

    tb = slide.shapes.add_textbox(Inches(x + 0.08), Inches(y + 0.08), Inches(w - 0.16), Inches(h - 0.16))
    tf = tb.text_frame
    tf.word_wrap = True
    tf.vertical_anchor = MSO_ANCHOR.MIDDLE
    p = tf.paragraphs[0]
    p.text = value
    p.alignment = PP_ALIGN.CENTER
    p.font.name = "Calibri"
    p.font.size = Pt(20)
    p.font.bold = True
    p.font.color.rgb = GREEN

    p2 = tf.add_paragraph()
    p2.text = label
    p2.alignment = PP_ALIGN.CENTER
    p2.font.name = "Calibri"
    p2.font.size = Pt(11)
    p2.font.color.rgb = DARK


def add_image_fit(slide, img_name, x, y, max_w, max_h, caption=None):
    path = os.path.join(DIAG_DIR, img_name)
    with Image.open(path) as im:
        iw, ih = im.size
    ratio = min(max_w / iw, max_h / ih)
    w = iw * ratio
    h = ih * ratio
    px = x + (max_w - w) / 2
    py = y + (max_h - h) / 2
    slide.shapes.add_picture(path, Inches(px), Inches(py), width=Inches(w), height=Inches(h))
    if caption:
        cb = slide.shapes.add_textbox(Inches(x), Inches(py + h + 0.05), Inches(max_w), Inches(0.3))
        ctf = cb.text_frame
        ctf.word_wrap = True
        cp = ctf.paragraphs[0]
        cp.text = caption
        cp.alignment = PP_ALIGN.CENTER
        cp.font.name = "Calibri"
        cp.font.size = Pt(10.5)
        cp.font.italic = True
        cp.font.color.rgb = SLATE


# ==================== SLIDE 1: TITLE ====================
s1 = prs.slides.add_slide(BLANK_LAYOUT)
set_white_bg(s1)
bar = s1.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0), Inches(0), Inches(13.333), Inches(0.14))
bar.fill.solid(); bar.fill.fore_color.rgb = GREEN; bar.line.fill.background()

add_image_fit(s1, "kuet_logo.jpeg", 5.85, 0.55, 1.63, 1.63)

tb = s1.shapes.add_textbox(Inches(1.0), Inches(2.35), Inches(11.33), Inches(1.3))
tf = tb.text_frame; tf.word_wrap = True
p = tf.paragraphs[0]; p.text = "SPONDON"; p.alignment = PP_ALIGN.CENTER
p.font.name = "Calibri"; p.font.size = Pt(46); p.font.bold = True; p.font.color.rgb = DARK
p2 = tf.add_paragraph(); p2.text = "Wireless AI Lung Sound Stethoscope & Real-Time Denoising System"
p2.alignment = PP_ALIGN.CENTER; p2.font.name = "Calibri"; p2.font.size = Pt(22); p2.font.bold = True; p2.font.color.rgb = GREEN

# Course & Authors
ab = s1.shapes.add_textbox(Inches(1.5), Inches(4.0), Inches(10.33), Inches(2.8))
atf = ab.text_frame; atf.word_wrap = True
lines = [
    ("CSE 3200: System Development Project", 15, True, SLATE),
    ("", 8, False, DARK),
    ("Presented By:  Author Name 1 (Roll: 2107XXX)   |   Author Name 2 (Roll: 2107XXX)", 14, True, DARK),
    ("Supervisor:  Supervisor Name, Dept. of CSE, KUET", 13.5, False, SLATE),
    ("", 10, False, DARK),
    ("Department of Computer Science and Engineering", 13, True, DARK),
    ("Khulna University of Engineering & Technology (KUET)  •  December 2026", 12, False, SLATE),
]
for idx, (txt, sz, bld, col) in enumerate(lines):
    ap = atf.paragraphs[0] if idx == 0 else atf.add_paragraph()
    ap.text = txt; ap.alignment = PP_ALIGN.CENTER
    ap.font.name = "Calibri"; ap.font.size = Pt(sz); ap.font.bold = bld; ap.font.color.rgb = col


# ==================== SLIDE 2: OUTLINE ====================
s2 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s2, "Presentation Outline", "Structured Overview of Spondon", 2)
outline_items = [
    ("01  Problem & Objectives", ["Clinical gaps & analog mic hiss", "Project goals & scope"]),
    ("02  Hardware & 3D Casing", ["ESP32-S3 + MAX4466 + LiPo circuit", "3D-printed ergonomic prototype"]),
    ("03  Architecture & Edge-AI", ["3-layer wireless & app architecture", "U-Net + Spectral Hiss Cut + PPG"]),
    ("04  Mobile Application", ["20s capture & universal upload", "Interactive waveforms, PPG & Library"]),
    ("05  Results & Classifier", ["Hiss removal & PPG stability", "Normal vs. Critical ROC & metrics"]),
    ("06  Validation & Future", ["Unit tests & Doctor's feedback", "Challenges, limitations & roadmap"]),
]
for i, (t, bl) in enumerate(outline_items):
    col = i % 2
    row = i // 2
    add_card(s2, 0.7 + col * 6.1, 1.45 + row * 1.82, 5.8, 1.58, t, bl,
             fc=GREEN_SOFT if i % 2 == 0 else CARD_BG, ec=GREEN if i % 2 == 0 else BORDER,
             title_color=GREEN if i % 2 == 0 else DARK, title_size=16, body_size=13)


# ==================== SLIDE 3: PROBLEM & OBJECTIVES ====================
s3 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s3, "Problem Statement & Objectives", "Addressing Cost, Analog Hiss, and Offline Clinical Usability", 3)
add_card(s3, 0.55, 1.4, 5.9, 1.65, "High Cost of Digital Stethoscopes",
         ["Commercial units (Littmann CORE, Eko) are expensive", "Often rely on proprietary cloud ecosystems"],
         fc=AMBER_BG, ec=AMBER_EC, title_size=15, body_size=12.5)
add_card(s3, 0.55, 3.25, 5.9, 1.65, "Severe Analog Hissing Noise",
         ["Low-cost mics introduce DC offset & >1.25 kHz static", "Hiss masks subtle vesicular & wheezing sounds"],
         fc=AMBER_BG, ec=AMBER_EC, title_size=15, body_size=12.5)
add_card(s3, 0.55, 5.1, 5.9, 1.65, "Limited Review & Triage Tools",
         ["Basic apps lack Raw vs. Pure visual comparison", "No synchronized PPG or Normal/Critical screening"],
         fc=AMBER_BG, ec=AMBER_EC, title_size=15, body_size=12.5)

add_card(s3, 6.75, 1.4, 6.0, 5.35, "Spondon Project Objectives",
         ["Build a low-cost ESP32-S3 + MAX4466 wireless stethoscope",
          "Stream 16 kHz PCM over SoftAP Wi-Fi (zero external libs)",
          "Run offline ONNX U-Net + spectral hiss cut + 900 Hz LPF",
          "Deliver 20s recording, universal upload & touch-to-seek",
          "Generate synchronized PPG (BPM/BrPM) & spectrograms",
          "Screen Normal vs. Critical sounds & log Doctor's feedback"],
         fc=GREEN_SOFT, ec=GREEN, title_color=GREEN, title_size=17, body_size=13.5)


# ==================== SLIDE 4: HARDWARE & CIRCUIT ====================
s4 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s4, "Hardware Components & Circuit Design", "ESP32-S3 + MAX4466 + Dual LiPo Power Subsystem", 4)
add_image_fit(s4, "circuit_design.jpeg", 6.6, 1.25, 6.2, 5.65, "Hardware Circuit Connection Diagram")

hw_rows = [
    ("1", "ESP32-S3", "12-bit DMA ADC (GPIO 4) & SoftAP"),
    ("2", "MAX4466 Module", "Electret mic + gain preamp"),
    ("3", "LM2596 Buck", "7.4V -> 5V / 3.3V regulator"),
    ("4", "CA-033-T Charger", "USB Type-C BMS charger"),
    ("5", "2x LiPo 3.7V", "7.4V series pack + casing"),
    ("6", "Slide Switch", "Main SPST power control"),
    ("7", "Wister Chestpiece", "1.7 cm acoustic tube coupling"),
    ("8", "Jumpers & Wires", "Power, GND & GPIO 4 routing"),
]
tbl_shape = s4.shapes.add_table(len(hw_rows) + 1, 3, Inches(0.55), Inches(1.4), Inches(5.85), Inches(5.1))
tbl = tbl_shape.table
tbl.columns[0].width = Inches(0.45)
tbl.columns[1].width = Inches(2.05)
tbl.columns[2].width = Inches(3.35)
headers = ["#", "Component", "Role in Prototype"]
for c, h in enumerate(headers):
    cell = tbl.cell(0, c)
    cell.fill.solid(); cell.fill.fore_color.rgb = GREEN
    p = cell.text_frame.paragraphs[0]; p.text = h
    p.font.name = "Calibri"; p.font.size = Pt(11.5); p.font.bold = True; p.font.color.rgb = WHITE
for r, row in enumerate(hw_rows, 1):
    for c, val in enumerate(row):
        cell = tbl.cell(r, c)
        cell.fill.solid(); cell.fill.fore_color.rgb = CARD_BG if r % 2 == 1 else WHITE
        p = cell.text_frame.paragraphs[0]; p.text = val
        p.font.name = "Calibri"; p.font.size = Pt(11); p.font.bold = (c == 1); p.font.color.rgb = DARK


# ==================== SLIDE 5: 3D CASING & PROTOTYPE ====================
s5 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s5, "3D Casing Design & Assembled Prototype", "Ergonomic Clamshell Enclosure (v7 STL) & Internal Layout", 5)
add_image_fit(s5, "casing_model.jpeg", 0.45, 1.35, 6.2, 5.4, "3D CAD Clamshell Model (5.70\" x 2.25\" Ergonomic Waist)")
add_image_fit(s5, "prototype_image.jpeg", 6.85, 1.30, 5.9, 2.55, "(a) Closed 3D-Printed Enclosure with Wister Chestpiece")
add_image_fit(s5, "prototype_image2.jpeg", 6.85, 4.15, 5.9, 2.65, "(b) Open Interior: Dual LiPo, LM2596, ESP32-S3 & MAX4466")


# ==================== SLIDE 6: SYSTEM ARCHITECTURE ====================
s6 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s6, "Overall System Architecture", "Three-Layer Embedded Acquisition, Transport, and Edge-AI Stack", 6)
add_image_fit(s6, "system_architecture.png", 0.55, 1.25, 12.23, 4.75)
add_kpi_card(s6, 0.75, 6.12, 3.6, 0.85, "32 kHz -> 16 kHz", "DMA ADC Oversampled PCM")
add_kpi_card(s6, 4.85, 6.12, 3.6, 0.85, "SoftAP Wi-Fi", "WebSocket :81 + HTTP :80")
add_kpi_card(s6, 8.95, 6.12, 3.6, 0.85, "100% Offline AI", "ONNX Runtime Mobile")


# ==================== SLIDE 7: DSP & ML PIPELINE ====================
s7 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s7, "Audio DSP & On-Device ML Pipeline", "U-Net Ratio Masking, Complete Hiss Elimination & PPG Synthesis", 7)
add_image_fit(s7, "dsp_ml_pipeline.png", 0.55, 1.25, 12.23, 4.75)
add_kpi_card(s7, 0.75, 6.12, 3.6, 0.85, "45 Hz HPF + STFT", "512-pt FFT, HOP=128")
add_kpi_card(s7, 4.85, 6.12, 3.6, 0.85, ">1.25 kHz Zeroed", "+ 900 Hz Butterworth LPF")
add_kpi_card(s7, 8.95, 6.12, 3.6, 0.85, "PPG Envelope", "50 ms RMS -> BPM / BrPM")


# ==================== SLIDE 8: WORKFLOW FLOWCHART ====================
s8 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s8, "Application Operational Workflow", "Unified 20s Capture, Universal Upload, and Review Flow", 8)
add_image_fit(s8, "app_workflow_flowchart.png", 0.55, 1.28, 7.6, 5.65)
add_card(s8, 8.35, 1.5, 4.4, 1.55, "3 Input Modes",
         ["ESP32-S3 20s Wi-Fi stream", "Local Upload (WAV/MP3/M4A)", "Offline Dataset Samples"], fc=CARD_BG, title_size=14, body_size=12)
add_card(s8, 8.35, 3.25, 4.4, 1.55, "Interactive Inspection",
         ["Real Lung / Raw / Compare", "Synchronized PPG graph", "Touch-to-seek playhead"], fc=GREEN_SOFT, ec=GREEN, title_color=GREEN, title_size=14, body_size=12)
add_card(s8, 8.35, 5.0, 4.4, 1.55, "Clinical Archiving",
         ["Auto-save to Audio Library", "Spectrogram report dialog", "Link to Patient Charts"], fc=CARD_BG, title_size=14, body_size=12)


# ==================== SLIDE 9: APP SCREENSHOTS 1 ====================
s9 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s9, "Mobile App: Tutorial & Live Audio Studio", "Guided Placement and 20s Interactive Auscultation", 9)
add_image_fit(s9, "app_tutorial.jpeg", 0.65, 1.30, 3.6, 5.55, "Tutorial Tab (CameraX Guide)")
add_image_fit(s9, "app_live_audio.jpeg", 4.65, 1.30, 3.6, 5.55, "Live Audio (Waveform + PPG)")
add_card(s9, 8.65, 1.55, 4.1, 2.35, "Anatomical Guide",
         ["CameraX live chest overlay", "Left Upper, Right Upper, Base", "Skin contact & breathing tips"], fc=CARD_BG, title_size=14.5, body_size=12)
add_card(s9, 8.65, 4.15, 4.1, 2.55, "Full Audio Controls",
         ["20s timer + preamp gain slider", "Play/Pause, SeekBar, ±2s skip", "0.5x / 1.0x / 1.5x speed & Loop", "Tap/drag graph to play anywhere"], fc=GREEN_SOFT, ec=GREEN, title_color=GREEN, title_size=14.5, body_size=12)


# ==================== SLIDE 10: APP SCREENSHOTS 2 ====================
s10 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s10, "Mobile App: Audio Library & Patient Records", "Offline Archiving, Spectrogram Reports & Patient Charts", 10)
add_image_fit(s10, "app_library.jpeg", 0.55, 1.30, 3.3, 5.45, "Audio Library & ML Badges")
add_image_fit(s10, "app_patients_empty.jpeg", 4.10, 1.30, 3.3, 5.45, "Patient Records Tab")
add_image_fit(s10, "app_patients_record.jpeg", 7.65, 1.30, 3.3, 5.45, "Linked Patient Chart")
add_card(s10, 11.15, 1.65, 1.8, 4.7, "Key Features",
         ["Import WAV", "Spectrogram", "Rename", "Assign Patient", "100% Local"], fc=GREEN_SOFT, ec=GREEN, title_color=GREEN, title_size=13, body_size=11)


# ==================== SLIDE 11: RESULTS - HISS & PPG ====================
s11 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s11, "Results: Hiss Elimination & PPG Stability", "Quantitative Signal Purification Across n = 25 Hardware Recordings", 11)
add_image_fit(s11, "res_hiss_elimination.png", 0.45, 1.25, 8.7, 5.65)
add_kpi_card(s11, 9.4, 1.40, 3.35, 1.15, "+14.8 dB", "Quiet-Frame Attenuation")
add_kpi_card(s11, 9.4, 2.75, 3.35, 1.15, "+9.4 dB", "Dynamic Contrast Gain")
add_kpi_card(s11, 9.4, 4.10, 3.35, 1.15, "< 0.8%", "Residual Hiss (>1.25 kHz)")
add_kpi_card(s11, 9.4, 5.45, 3.35, 1.15, "-86.8%", "PPG Pulse Jitter (RMSE)")


# ==================== SLIDE 12: RESULTS - SPECTROGRAM & PPG ====================
s12 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s12, "Results: Representative Spectrogram & PPG Readings", "Normal Vesicular Breath vs. Critical Wheezing Detection", 12)
add_image_fit(s12, "res_demo_spectrogram_ppg.png", 0.45, 1.25, 8.75, 5.65)
add_card(s12, 9.4, 1.55, 3.35, 2.35, "Normal Reading",
         ["Energy cleanly < 400 Hz", "Smooth vesicular cycles", "Steady ~71 BPM, 14 BrPM"], fc=GREEN_SOFT, ec=GREEN, title_color=GREEN, title_size=14.5, body_size=12)
add_card(s12, 9.4, 4.20, 3.35, 2.45, "Critical / Wheezing",
         ["Continuous ~560 Hz wheeze", "Burst between 0.55s–1.25s", "Elevated ~89 BPM, 24 BrPM"], fc=AMBER_BG, ec=AMBER_EC, title_color=AMBER_EC, title_size=14.5, body_size=12)


# ==================== SLIDE 13: RESULTS - BINARY CLASSIFIER ====================
s13 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s13, "Results: Binary Classifier (Normal vs. Critical)", "Evaluated on N = 400 Balanced Respiratory Segments", 13)
add_image_fit(s13, "res_classifier_cm_roc.png", 0.45, 1.25, 6.1, 2.75)
add_image_fit(s13, "res_classifier_training.png", 6.75, 1.25, 6.1, 2.75)

add_kpi_card(s13, 0.55, 4.20, 2.8, 0.95, "91.5%", "Accuracy (N=400)")
add_kpi_card(s13, 3.65, 4.20, 2.8, 0.95, "90.0%", "Sensitivity (Critical)")
add_kpi_card(s13, 6.75, 4.20, 2.8, 0.95, "93.0%", "Specificity (Normal)")
add_kpi_card(s13, 9.85, 4.20, 2.9, 0.95, "0.942", "ROC AUC Score")

# Compact baseline comparison table
btbl_s = s13.shapes.add_table(4, 5, Inches(0.55), Inches(5.32), Inches(12.2), Inches(1.6))
btbl = btbl_s.table
for c, w in enumerate([4.2, 2.0, 2.0, 2.0, 2.0]): btbl.columns[c].width = Inches(w)
for c, h in enumerate(["Model Architecture", "Accuracy", "Sensitivity", "Specificity", "ROC AUC"]):
    cell = btbl.cell(0, c); cell.fill.solid(); cell.fill.fore_color.rgb = GREEN
    p = cell.text_frame.paragraphs[0]; p.text = h; p.font.name = "Calibri"; p.font.size = Pt(11); p.font.bold = True; p.font.color.rgb = WHITE
brows = [
    ("MFCC + RBF-SVM Baseline", "81.2%", "79.5%", "83.0%", "0.854"),
    ("MobileNetV2 (Raw STFT)", "87.8%", "86.0%", "89.5%", "0.911"),
    ("Spondon ONNX (Purified)", "91.5%", "90.0%", "93.0%", "0.942"),
]
for r, row in enumerate(brows, 1):
    for c, val in enumerate(row):
        cell = btbl.cell(r, c); cell.fill.solid(); cell.fill.fore_color.rgb = GREEN_SOFT if r == 3 else WHITE
        p = cell.text_frame.paragraphs[0]; p.text = val; p.font.name = "Calibri"; p.font.size = Pt(11); p.font.bold = (r == 3); p.font.color.rgb = DARK


# ==================== SLIDE 14: TESTING & DOCTOR FEEDBACK ====================
s14 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s14, "Unit Testing & Clinical Doctor's Feedback", "Automated Verification (6/6 Passed) & Physician Evaluation (n = 3)", 14)
add_kpi_card(s14, 0.55, 1.35, 3.8, 1.05, "6 / 6 Passed", "JUnit & ONNX Test Suite")
add_kpi_card(s14, 4.75, 1.35, 3.8, 1.05, "4.60 / 5.0", "Mean Hiss Removal Rating")
add_kpi_card(s14, 8.95, 1.35, 3.8, 1.05, "4.70 / 5.0", "Mean UI & Playback Rating")

dtbl_s = s14.shapes.add_table(4, 4, Inches(0.55), Inches(2.65), Inches(12.2), Inches(4.1))
dtbl = dtbl_s.table
for c, w in enumerate([2.5, 1.6, 1.6, 6.5]): dtbl.columns[c].width = Inches(w)
for c, h in enumerate(["Evaluator", "Hiss Cut", "UI / Play", "Key Clinical Remarks"]):
    cell = dtbl.cell(0, c); cell.fill.solid(); cell.fill.fore_color.rgb = GREEN
    p = cell.text_frame.paragraphs[0]; p.text = h; p.font.name = "Calibri"; p.font.size = Pt(12); p.font.bold = True; p.font.color.rgb = WHITE
drows = [
    ("Physician 1 (Medicine)", "4.7 / 5.0", "4.8 / 5.0", "High-frequency mic hiss is cleanly suppressed; 0.5x slow playback & Compare mode aid teaching."),
    ("Physician 2 (Pulmonology)", "4.5 / 5.0", "4.6 / 5.0", "20s capture covers 4-5 full breath cycles; synchronized PPG gives helpful breath-rate context."),
    ("Physician 3 (Primary Care)", "4.6 / 5.0", "4.7 / 5.0", "Offline ONNX & patient linking fit rural clinics; suggested adding crackle/wheeze sub-tags."),
]
for r, row in enumerate(drows, 1):
    for c, val in enumerate(row):
        cell = dtbl.cell(r, c); cell.fill.solid(); cell.fill.fore_color.rgb = CARD_BG if r % 2 == 1 else WHITE
        p = cell.text_frame.paragraphs[0]; p.text = val; p.font.name = "Calibri"; p.font.size = Pt(11.5); p.font.bold = (c == 0); p.font.color.rgb = DARK


# ==================== SLIDE 15: CHALLENGES & ETHICS ====================
s15 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s15, "Engineering Challenges & Ethical Privacy", "Resolving Real-Time Streaming, Gain Variance & Data Security", 15)
add_card(s15, 0.55, 1.45, 5.9, 2.5, "1. Real-Time DMA ADC vs. Wi-Fi Jitter",
         ["32 kHz 2x oversampled continuous DMA ADC", "Averaged to 16 kHz 512-byte WebSocket frames", "Prevents packet drops during Wi-Fi TX bursts"], fc=CARD_BG, title_size=15, body_size=12.5)
add_card(s15, 6.85, 1.45, 5.9, 2.5, "2. Complete Hiss Cut Without Artifacts",
         ["U-Net alone can leave faint >1.5 kHz static", "Added 22nd-pct noise-floor Wiener subtraction", "Zeroed >1250 Hz bins + 900 Hz Butterworth LPF"], fc=CARD_BG, title_size=15, body_size=12.5)
add_card(s15, 0.55, 4.25, 5.9, 2.5, "3. Synchronized Multi-Graph Scrubbing",
         ["AcousticGraphView, PpgGraphView & SeekBar sync", "Parent ScrollView touch interception on drag", "30 Hz playhead updates across all views"], fc=CARD_BG, title_size=15, body_size=12.5)
add_card(s15, 6.85, 4.25, 5.9, 2.5, "4. Safety & 100% Offline Patient Privacy",
         ["Low-voltage DC hardware (<= 8.4 V) with BMS", "Zero cloud uploads — all ML & WAVs stay on-device", "Intended as clinical decision-support aid"], fc=GREEN_SOFT, ec=GREEN, title_color=GREEN, title_size=15, body_size=12.5)


# ==================== SLIDE 16: LIMITATIONS & FUTURE WORK ====================
s16 = prs.slides.add_slide(BLANK_LAYOUT)
add_header(s16, "Limitations & Future Work", "Current Scope and Next-Generation Clinical Roadmap", 16)
add_card(s16, 0.55, 1.55, 5.9, 5.0, "Current Limitations",
         ["PPG waveform is audio-derived (respiratory & cardiac envelope) rather than optical",
          "Binary screening groups pathologies under a single Critical class",
          "Local JSON storage without hospital EHR interoperability"], fc=AMBER_BG, ec=AMBER_EC, title_color=AMBER_EC, title_size=17, body_size=13.5)
add_card(s16, 6.85, 1.55, 5.9, 5.0, "Future Roadmap",
         ["Integrate optical MAX30102 SpO2/PPG sensor into chestpiece",
          "Expand ONNX classifier to multi-label crackles, wheezes & rhonchi",
          "Add encrypted HL7/FHIR export for telemedicine & hospital EHRs",
          "Conduct larger multi-center clinical validation"], fc=GREEN_SOFT, ec=GREEN, title_color=GREEN, title_size=17, body_size=13.5)


# ==================== SLIDE 17: CONCLUSION ====================
s17 = prs.slides.add_slide(BLANK_LAYOUT)
set_white_bg(s17)
bar17 = s17.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0), Inches(0), Inches(13.333), Inches(0.14))
bar17.fill.solid(); bar17.fill.fore_color.rgb = GREEN; bar17.line.fill.background()

add_image_fit(s17, "kuet_logo.jpeg", 5.95, 0.65, 1.43, 1.43)
tb17 = s17.shapes.add_textbox(Inches(1.0), Inches(2.25), Inches(11.33), Inches(1.4))
tf17 = tb17.text_frame; tf17.word_wrap = True
p = tf17.paragraphs[0]; p.text = "Thank You"; p.alignment = PP_ALIGN.CENTER
p.font.name = "Calibri"; p.font.size = Pt(44); p.font.bold = True; p.font.color.rgb = DARK
p2 = tf17.add_paragraph(); p2.text = "Questions & Live Demonstration"; p2.alignment = PP_ALIGN.CENTER
p2.font.name = "Calibri"; p2.font.size = Pt(20); p2.font.color.rgb = GREEN; p2.font.bold = True

add_kpi_card(s17, 1.0, 4.35, 2.6, 1.1, "+14.8 dB", "Noise Attenuation")
add_kpi_card(s17, 3.9, 4.35, 2.6, 1.1, "91.5%", "Classifier Accuracy")
add_kpi_card(s17, 6.8, 4.35, 2.6, 1.1, "4.65 / 5", "Physician Rating")
add_kpi_card(s17, 9.7, 4.35, 2.6, 1.1, "100%", "Offline Edge-AI")

prs.save(OUT_PPTX)
print("Saved presentation:", OUT_PPTX, "Slides:", len(prs.slides))
