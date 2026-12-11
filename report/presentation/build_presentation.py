"""Generate the plain, image-rich 15-slide presentation for Wireless Digital Stethoscope."""
import os
from pptx import Presentation
from pptx.util import Inches, Pt
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE
from PIL import Image

BASE_DIR = r"D:\FINAL SYSTEM\SpondonApp\SpondonApp\report"
FIG_DIR = os.path.join(BASE_DIR, "figures")
OUT_DIR = os.path.join(BASE_DIR, "presentation")
ASSET_DIR = os.path.join(OUT_DIR, "assets")
OUT_PPTX = os.path.join(OUT_DIR, "Wireless_Digital_Stethoscope_Presentation.pptx")

os.makedirs(OUT_DIR, exist_ok=True)

# Theme colors (plain white background + blue keywords, matching reference slides)
WHITE = RGBColor(0xFF, 0xFF, 0xFF)
BLACK = RGBColor(0x1A, 0x1A, 0x1A)
GRAY = RGBColor(0x55, 0x5E, 0x68)
LIGHT_BG = RGBColor(0xF5, 0xF8, 0xFC)
BORDER_GRAY = RGBColor(0xD6, 0xE0, 0xEB)
BLUE = RGBColor(0x15, 0x65, 0xC0)       # primary keyword blue
DARK_BLUE = RGBColor(0x0D, 0x47, 0xA1)
RED = RGBColor(0xC6, 0x28, 0x28)
FONT_NAME = "Calibri"

prs = Presentation()
prs.slide_width = Inches(13.333)
prs.slide_height = Inches(7.5)
BLANK_LAYOUT = prs.slide_layouts[6]

TOTAL_SLIDES = 15


def add_header_footer(slide, title_text, slide_num, subtitle_tag=None):
    """Add clean top blue accent line, slide title, and bottom-right slide number."""
    # Top thin blue bar
    bar = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0), Inches(0), Inches(13.333), Inches(0.08))
    bar.fill.solid()
    bar.fill.fore_color.rgb = BLUE
    bar.line.fill.background()

    # Title
    tb = slide.shapes.add_textbox(Inches(0.55), Inches(0.22), Inches(10.8), Inches(0.60))
    tf = tb.text_frame
    tf.word_wrap = True
    tf.margin_left = tf.margin_right = tf.margin_top = tf.margin_bottom = 0
    p = tf.paragraphs[0]
    run = p.add_run()
    run.text = title_text
    run.font.name = FONT_NAME
    run.font.size = Pt(26)
    run.font.bold = True
    run.font.color.rgb = DARK_BLUE

    if subtitle_tag:
        tag_box = slide.shapes.add_textbox(Inches(10.6), Inches(0.28), Inches(2.2), Inches(0.45))
        tp = tag_box.text_frame.paragraphs[0]
        tp.alignment = PP_ALIGN.RIGHT
        tr = tp.add_run()
        tr.text = subtitle_tag
        tr.font.name = FONT_NAME
        tr.font.size = Pt(13)
        tr.font.bold = True
        tr.font.color.rgb = BLUE

    # Thin divider line under title
    line = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0.55), Inches(0.86), Inches(12.23), Inches(0.02))
    line.fill.solid()
    line.fill.fore_color.rgb = BORDER_GRAY
    line.line.fill.background()

    # Footer
    ft = slide.shapes.add_textbox(Inches(0.55), Inches(7.12), Inches(12.23), Inches(0.30))
    fp = ft.text_frame.paragraphs[0]
    fp.alignment = PP_ALIGN.RIGHT
    fr = fp.add_run()
    fr.text = f"{slide_num} / {TOTAL_SLIDES}"
    fr.font.name = FONT_NAME
    fr.font.size = Pt(11)
    fr.font.color.rgb = GRAY


def add_rich_line(p, segments, font_size=15, align=PP_ALIGN.LEFT):
    """Add mixed black/blue text runs to paragraph p. segments = [(text, is_blue, is_bold), ...]"""
    p.alignment = align
    for text, is_blue, is_bold in segments:
        r = p.add_run()
        r.text = text
        r.font.name = FONT_NAME
        r.font.size = Pt(font_size)
        r.font.bold = is_bold
        r.font.color.rgb = BLUE if is_blue else BLACK


def add_picture_fit(slide, img_path, left, top, max_w, max_h, center=True):
    """Place image preserving aspect ratio inside (max_w, max_h) box."""
    with Image.open(img_path) as im:
        iw, ih = im.size
    aspect = iw / ih
    box_aspect = max_w / max_h
    if aspect > box_aspect:
        w = max_w
        h = max_w / aspect
    else:
        h = max_h
        w = max_h * aspect
    x = left + (max_w - w) / 2 if center else left
    y = top + (max_h - h) / 2 if center else top
    return slide.shapes.add_picture(img_path, Inches(x), Inches(y), Inches(w), Inches(h))


def add_card(slide, left, top, w, h, title=None, title_color=BLUE):
    """Add a subtle light-gray/white bordered card."""
    card = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(left), Inches(top), Inches(w), Inches(h))
    card.adjustments[0] = 0.03
    card.fill.solid()
    card.fill.fore_color.rgb = LIGHT_BG
    card.line.color.rgb = BORDER_GRAY
    card.line.width = Pt(1)
    if title:
        tb = slide.shapes.add_textbox(Inches(left + 0.14), Inches(top + 0.08), Inches(w - 0.28), Inches(0.34))
        tf = tb.text_frame
        tf.margin_left = tf.margin_right = tf.margin_top = tf.margin_bottom = 0
        p = tf.paragraphs[0]
        r = p.add_run()
        r.text = title
        r.font.name = FONT_NAME
        r.font.size = Pt(14)
        r.font.bold = True
        r.font.color.rgb = title_color
    return card


def add_audio_button(slide, wav_path, left, top, size=0.52, label=None, label_color=BLUE):
    """Embed a playable WAV file with speaker icon poster frame + optional caption."""
    poster = os.path.join(ASSET_DIR, "audio_icon.png")
    slide.shapes.add_movie(
        wav_path,
        Inches(left), Inches(top), Inches(size), Inches(size),
        poster_frame_image=poster,
        mime_type="audio/wav",
    )
    if label:
        tb = slide.shapes.add_textbox(Inches(left + size + 0.08), Inches(top + 0.08), Inches(2.2), Inches(0.38))
        tf = tb.text_frame
        tf.margin_left = tf.margin_top = 0
        p = tf.paragraphs[0]
        r = p.add_run()
        r.text = label
        r.font.name = FONT_NAME
        r.font.size = Pt(12)
        r.font.bold = True
        r.font.color.rgb = label_color


def fig(name):
    return os.path.join(FIG_DIR, name)


def asset(name):
    return os.path.join(ASSET_DIR, name)


# ==============================================================================
# SLIDE 1: TITLE SLIDE
# ==============================================================================
s1 = prs.slides.add_slide(BLANK_LAYOUT)
bar = s1.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0), Inches(0), Inches(13.333), Inches(0.12))
bar.fill.solid(); bar.fill.fore_color.rgb = BLUE; bar.line.fill.background()

add_picture_fit(s1, fig("kuet_logo.jpeg"), 6.02, 0.55, 1.30, 1.15)

tb = s1.shapes.add_textbox(Inches(1.0), Inches(2.05), Inches(11.333), Inches(1.4))
tf = tb.text_frame; tf.word_wrap = True
p = tf.paragraphs[0]; p.alignment = PP_ALIGN.CENTER
r = p.add_run(); r.text = "Wireless Digital Stethoscope"
r.font.name = FONT_NAME; r.font.size = Pt(40); r.font.bold = True; r.font.color.rgb = DARK_BLUE

p2 = tf.add_paragraph(); p2.alignment = PP_ALIGN.CENTER; p2.space_before = Pt(8)
add_rich_line(p2, [
    ("Real-Time ", False, False),
    ("On-Device Lung Sound Denoising", True, True),
    (" Using ", False, False),
    ("Deep Learning", True, True),
], font_size=20, align=PP_ALIGN.CENTER)

tb_auth = s1.shapes.add_textbox(Inches(1.5), Inches(3.95), Inches(10.333), Inches(1.6))
tf_a = tb_auth.text_frame; tf_a.word_wrap = True
for line_segs, sp in [
    ([("Presented by", False, True)], 0),
    ([("Mehrab Hossen Sakal ", True, True), ("(Roll: 2207066)   &   ", False, False), ("Md. Abu Sufian ", True, True), ("(Roll: 2207072)", False, False)], 6),
    ([("Supervised by: ", False, True), ("Dr. Md. Milon Islam", True, True), (", Assistant Professor, Dept. of CSE, KUET", False, False)], 14),
    ([("Department of Computer Science and Engineering, KUET  •  December 2026", False, False)], 14),
]:
    pa = tf_a.paragraphs[0] if sp == 0 else tf_a.add_paragraph()
    pa.space_before = Pt(sp)
    add_rich_line(pa, line_segs, font_size=15, align=PP_ALIGN.CENTER)


# ==============================================================================
# SLIDE 2: OUTLINE
# ==============================================================================
s2 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s2, "Outline", 2)

outline_items = [
    ("01", "Problem Statement", "Noise challenges in low-cost auscultation"),
    ("02", "Lung Sounds & Waveforms", "Acoustic characteristics & before/after audio"),
    ("03", "Proposed Solution", "Wireless capture + offline Android U-Net"),
    ("04", "Hardware Design (2 Slides)", "Block diagram, wiring, CAD & prototype"),
    ("05", "Software Design (4 Slides)", "App UI, architecture, denoising & training"),
    ("06", "Results & Future Work", "SI-SDR gains, latency, references & roadmap"),
]
for idx, (num, head, sub) in enumerate(outline_items):
    col = idx // 3
    row = idx % 3
    x = 0.85 + col * 6.05
    y = 1.35 + row * 1.75
    add_card(s2, x, y, 5.55, 1.40)
    badge = s2.shapes.add_shape(MSO_SHAPE.OVAL, Inches(x + 0.25), Inches(y + 0.34), Inches(0.72), Inches(0.72))
    badge.fill.solid(); badge.fill.fore_color.rgb = BLUE; badge.line.fill.background()
    bp = badge.text_frame.paragraphs[0]; bp.alignment = PP_ALIGN.CENTER
    br = bp.add_run(); br.text = num; br.font.name = FONT_NAME; br.font.size = Pt(18); br.font.bold = True; br.font.color.rgb = WHITE

    tb = s2.shapes.add_textbox(Inches(x + 1.15), Inches(y + 0.26), Inches(4.2), Inches(0.95))
    tf = tb.text_frame; tf.word_wrap = True
    p = tf.paragraphs[0]
    r = p.add_run(); r.text = head; r.font.name = FONT_NAME; r.font.size = Pt(18); r.font.bold = True; r.font.color.rgb = DARK_BLUE
    p2 = tf.add_paragraph(); p2.space_before = Pt(4)
    r2 = p2.add_run(); r2.text = sub; r2.font.name = FONT_NAME; r2.font.size = Pt(13); r2.font.color.rgb = GRAY


# ==============================================================================
# SLIDE 3: PROBLEM STATEMENT
# ==============================================================================
s3 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s3, "Problem Statement", 3)

# Left visual: Lungs + noise comparison
add_card(s3, 0.55, 1.10, 4.40, 5.75, "Why Lung Auscultation Fails in Noisy Clinics")
add_picture_fit(s3, asset("lungs_diagram.png"), 0.80, 1.60, 3.90, 4.45)
tb = s3.shapes.add_textbox(Inches(0.75), Inches(6.15), Inches(4.0), Inches(0.55))
tf = tb.text_frame; tf.word_wrap = True
add_rich_line(tf.paragraphs[0], [
    ("Subtle ", False, False), ("wheezes & crackles", True, True), (" are easily masked by ambient & handling noise.", False, False)
], font_size=13, align=PP_ALIGN.CENTER)

# Right: 3 visual problem cards
probs = [
    ("1. Broadband & Handling Noise",
     [("Clinic chatter, friction, and power-rail noise mask ", False, False), ("70 Hz – 2.5 kHz", True, True), (" lung sounds.", False, False)]),
    ("2. Classical Filters Distort Signal",
     [("Simple ", False, False), ("band-pass / spectral subtraction", True, True), (" removes overlapping breath details.", False, False)]),
    ("3. Cloud / PC Dependency",
     [("Existing deep denoisers require ", False, False), ("desktop GPUs or internet", True, True), (", unusable in rural clinics.", False, False)]),
]
for i, (ptitle, psegs) in enumerate(probs):
    y = 1.10 + i * 1.96
    add_card(s3, 5.25, y, 7.53, 1.72, ptitle, title_color=DARK_BLUE)
    tb = s3.shapes.add_textbox(Inches(5.45), Inches(y + 0.58), Inches(7.15), Inches(0.95))
    tf = tb.text_frame; tf.word_wrap = True
    add_rich_line(tf.paragraphs[0], psegs, font_size=16)


# ==============================================================================
# SLIDE 4: HOW LUNG SOUND SOUNDS LIKE & WAVEFORMS (+ BEFORE/AFTER AUDIO)
# ==============================================================================
s4 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s4, "Lung Sounds: Waveforms & Audio", 4, "With Audio Samples")

# Left: Lung sound types waveforms
add_card(s4, 0.55, 1.08, 5.35, 5.82, "Typical Lung Sound Waveforms")
add_picture_fit(s4, asset("lung_sounds_waveforms.png"), 0.70, 1.48, 5.05, 4.40)
tb = s4.shapes.add_textbox(Inches(0.75), Inches(5.98), Inches(4.95), Inches(0.80))
tf = tb.text_frame; tf.word_wrap = True
add_rich_line(tf.paragraphs[0], [
    ("Normal: ", True, True), ("70–600 Hz   •   ", False, False),
    ("Wheeze: ", True, True), ("100–1000 Hz   •   ", False, False),
    ("Crackle: ", True, True), ("200–2000 Hz", False, False),
], font_size=13, align=PP_ALIGN.CENTER)

# Right: Real Before & After Waveforms + Playable Audio Buttons
add_card(s4, 6.10, 1.08, 6.68, 5.82, "Real Prototype Recording: Before vs. After Denoising")
add_picture_fit(s4, asset("before_after_waveforms.png"), 6.22, 1.46, 6.44, 4.15)

# Audio buttons below the plot
add_audio_button(s4, asset("audio_before.wav"), 6.55, 5.82, size=0.55, label="Play Before (Noisy)", label_color=RED)
add_audio_button(s4, asset("audio_after.wav"), 9.75, 5.82, size=0.55, label="Play After (Denoised)", label_color=BLUE)

tb_note = s4.shapes.add_textbox(Inches(6.25), Inches(6.48), Inches(6.38), Inches(0.35))
add_rich_line(tb_note.text_frame.paragraphs[0], [
    ("Click speaker icons to compare ", False, False),
    ("raw noisy audio", True, True),
    (" vs. ", False, False),
    ("on-device U-Net output", True, True),
], font_size=12, align=PP_ALIGN.CENTER)


# ==============================================================================
# SLIDE 5: WHAT OUR SOLUTION / PROJECT IS
# ==============================================================================
s5 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s5, "Our Solution: Wireless Digital Stethoscope", 5)

add_picture_fit(s5, fig("01_system_architecture.png"), 0.55, 1.05, 8.20, 4.15)

# Right side photos: Screening + Result screen
add_card(s5, 8.95, 1.05, 3.83, 2.02, "Chest Auscultation")
add_picture_fit(s5, fig("screening_1.jpeg"), 9.10, 1.44, 3.53, 1.52)

add_card(s5, 8.95, 3.18, 3.83, 2.02, "Offline App Analysis")
add_picture_fit(s5, fig("screen_result.jpeg"), 9.10, 3.55, 3.53, 1.56)

# Bottom 3 key pillars
pillars = [
    ("Digital Hardware", [("INMP441 I2S + ESP32-S3", True, True), (" streams 16 kHz PCM over Wi-Fi", False, False)]),
    ("Offline AI Denoising", [("1.58M U-Net (ONNX)", True, True), (" cleans 20 s audio in ", False, False), ("0.43 s", True, True)]),
    ("Clinical Visualization", [("Raw/Clean ", False, False), ("Waveforms, STFT & PPG", True, True), (" on Android", False, False)]),
]
for i, (t, segs) in enumerate(pillars):
    x = 0.55 + i * 4.15
    add_card(s5, x, 5.42, 3.93, 1.48, t, title_color=DARK_BLUE)
    tb = s5.shapes.add_textbox(Inches(x + 0.16), Inches(5.90), Inches(3.62), Inches(0.85))
    tf = tb.text_frame; tf.word_wrap = True
    add_rich_line(tf.paragraphs[0], segs, font_size=13)


# ==============================================================================
# SLIDE 6: HARDWARE (1/2) — ARCHITECTURE & CIRCUIT
# ==============================================================================
s6 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s6, "Hardware (1/2): Block Diagram & Wiring", 6, "Hardware")

add_card(s6, 0.55, 1.08, 6.20, 4.55, "System Block Diagram")
add_picture_fit(s6, fig("02_hardware_block.png"), 0.70, 1.48, 5.90, 4.00)

add_card(s6, 6.95, 1.08, 5.83, 4.55, "Prototype Wiring Schematic")
add_picture_fit(s6, fig("spondon_circuit_diagram.png"), 7.10, 1.48, 5.53, 4.00)

add_card(s6, 0.55, 5.80, 12.23, 1.12)
tb = s6.shapes.add_textbox(Inches(0.75), Inches(6.04), Inches(11.83), Inches(0.65))
tf = tb.text_frame; tf.word_wrap = True
add_rich_line(tf.paragraphs[0], [
    ("Key Modules:  ", False, True),
    ("ESP32-S3", True, True), (" (Wi-Fi SoftAP + WebSocket)   •   ", False, False),
    ("INMP441", True, True), (" (24-bit I2S MEMS, no analog hiss)   •   ", False, False),
    ("LM2596 5 V", True, True), (" + ", False, False),
    ("2× 3.7 V Li-Po", True, True), (" + USB-C Charger", False, False),
], font_size=14, align=PP_ALIGN.CENTER)


# ==============================================================================
# SLIDE 7: HARDWARE (2/2) — 3D CAD CASING & PROTOTYPE
# ==============================================================================
s7 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s7, "Hardware (2/2): 3D CAD & Physical Prototype", 7, "Hardware")

add_card(s7, 0.55, 1.08, 6.45, 5.82, "SolidWorks 3D CAD Casing (5.70 × 2.25 in)")
add_picture_fit(s7, fig("casing_model.jpeg"), 0.68, 1.48, 6.19, 4.75)
tb = s7.shapes.add_textbox(Inches(0.72), Inches(6.30), Inches(6.10), Inches(0.50))
tf = tb.text_frame; tf.word_wrap = True
add_rich_line(tf.paragraphs[0], [
    ("Snap-fit clamshell: ", False, False), ("1.70 cm tube bore", True, True), (", side switch slot & rear ", False, False), ("USB-C cutout", True, True),
], font_size=13, align=PP_ALIGN.CENTER)

add_card(s7, 7.20, 1.08, 2.68, 2.80, "Closed Prototype")
add_picture_fit(s7, fig("pt_1.jpeg"), 7.32, 1.46, 2.44, 2.30)

add_card(s7, 10.10, 1.08, 2.68, 2.80, "Internal Assembly")
add_picture_fit(s7, fig("pt_2.jpeg"), 10.22, 1.46, 2.44, 2.30)

add_card(s7, 7.20, 4.05, 5.58, 2.85, "Live Lung Sound Screening")
add_picture_fit(s7, fig("screening_2.jpeg"), 7.35, 4.44, 5.28, 2.34)


# ==============================================================================
# SLIDE 8: SOFTWARE (1/4) — APP DESIGN
# ==============================================================================
s8 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s8, "Software (1/4): Android App Design", 8, "Software")

# Top: App user flow
add_card(s8, 0.55, 1.02, 12.23, 1.80, "User Workflow")
add_picture_fit(s8, fig("06_app_user_flow.png"), 0.70, 1.36, 11.93, 1.38)

# Bottom: 6 app screenshots side by side
screens = [
    ("screen_live_audio.jpeg", "Live Audio"),
    ("screen_raw_view.jpeg", "Raw View"),
    ("screen_result.jpeg", "Cleaned Spec."),
    ("screen_ppg_player.jpeg", "PPG & Player"),
    ("screen_library.jpeg", "Library (-17.1 dB)"),
    ("screen_tutorial.jpeg", "Tutorial Guide"),
]
for i, (fname, cap) in enumerate(screens):
    x = 0.55 + i * 2.06
    add_card(s8, x, 2.98, 1.94, 3.92)
    add_picture_fit(s8, fig(fname), x + 0.08, 3.06, 1.78, 3.35)
    tb = s8.shapes.add_textbox(Inches(x + 0.04), Inches(6.48), Inches(1.86), Inches(0.36))
    add_rich_line(tb.text_frame.paragraphs[0], [(cap, True, True)], font_size=12, align=PP_ALIGN.CENTER)


# ==============================================================================
# SLIDE 9: SOFTWARE (2/4) — ARCHITECTURE
# ==============================================================================
s9 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s9, "Software (2/4): Firmware & App Architecture", 9, "Software")

add_card(s9, 0.55, 1.08, 6.25, 5.05, "ESP32-S3 Firmware (16 kHz I2S → WebSocket)")
add_picture_fit(s9, fig("03_firmware_flowchart.png"), 0.68, 1.48, 5.99, 4.50)

add_card(s9, 7.00, 1.08, 5.78, 5.05, "Android App Processing Flowchart")
add_picture_fit(s9, fig("11_app_process_flowchart.png"), 7.12, 1.48, 5.54, 4.50)

add_card(s9, 0.55, 6.26, 12.23, 0.68)
tb = s9.shapes.add_textbox(Inches(0.75), Inches(6.42), Inches(11.83), Inches(0.38))
add_rich_line(tb.text_frame.paragraphs[0], [
    ("ESP32-S3 streams ", False, False), ("512-sample (32 ms)", True, True),
    (" PCM16 packets for ", False, False), ("20 s", True, True),
    ("  •  App executes ", False, False), ("ONNX Runtime Mobile", True, True), (" fully offline", False, False)
], font_size=14, align=PP_ALIGN.CENTER)


# ==============================================================================
# SLIDE 10: SOFTWARE (3/4) — DENOISING WORKFLOW
# ==============================================================================
s10 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s10, "Software (3/4): On-Device Denoising Workflow", 10, "Software")

add_card(s10, 0.55, 1.05, 12.23, 2.38, "End-to-End DSP + U-Net Pipeline")
add_picture_fit(s10, fig("05_dsp_ml_pipeline.png"), 0.70, 1.40, 11.93, 1.92)

add_card(s10, 0.55, 3.58, 7.15, 3.32, "1.58M-Parameter U-Net Mask Predictor")
add_picture_fit(s10, fig("08_unet_architecture.png"), 0.68, 3.96, 6.89, 2.82)

add_card(s10, 7.90, 3.58, 4.88, 3.32, "Data & Tensor Flow")
add_picture_fit(s10, fig("07_data_flow.png"), 8.05, 3.96, 4.58, 2.82)


# ==============================================================================
# SLIDE 11: SOFTWARE (4/4) — MODEL TRAINING
# ==============================================================================
s11 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s11, "Software (4/4): U-Net Model Training", 11, "Software")

add_card(s11, 0.55, 1.08, 7.00, 4.65, "Training Pipeline (SPRSound + Synthetic Noise)")
add_picture_fit(s11, fig("10_training_pipeline.png"), 0.70, 1.48, 6.70, 4.10)

add_card(s11, 7.75, 1.08, 5.03, 4.65, "Validation Convergence (24 Epochs)")
add_picture_fit(s11, fig("res_training_curves.png"), 7.88, 1.48, 4.77, 4.10)

add_card(s11, 0.55, 5.90, 12.23, 1.02)
tb = s11.shapes.add_textbox(Inches(0.75), Inches(6.14), Inches(11.83), Inches(0.55))
add_rich_line(tb.text_frame.paragraphs[0], [
    ("Dataset: ", False, True), ("1,772 recordings (243 patients)", True, True),
    ("   •   Patient-split test: ", False, False), ("258 recordings (37 patients)", True, True),
    ("   •   Exported to ", False, False), ("6.0 MB ONNX", True, True),
], font_size=14, align=PP_ALIGN.CENTER)


# ==============================================================================
# SLIDE 12: RESULTS
# ==============================================================================
s12 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s12, "Results: Quantitative & Qualitative Performance", 12)

add_card(s12, 0.55, 1.05, 6.10, 3.25, "SI-SDR Comparison on Unseen Test Set")
add_picture_fit(s12, fig("res_denoising_comparison.png"), 0.68, 1.42, 5.84, 2.76)

add_card(s12, 6.85, 1.05, 5.93, 3.25, "Real Stethoscope Recording (Before vs. After)")
add_picture_fit(s12, fig("res_real_example.png"), 6.98, 1.42, 5.67, 2.76)

# Bottom left: Spectrogram comparison
add_card(s12, 0.55, 4.45, 6.10, 2.45, "Test Spectrogram Example")
add_picture_fit(s12, fig("res_spectrogram_example.png"), 0.68, 4.80, 5.84, 2.00)

# Bottom right: Key KPIs + Audio playback
add_card(s12, 6.85, 4.45, 5.93, 2.45, "Key Measured Gains & Audio Demo")
tb = s12.shapes.add_textbox(Inches(7.05), Inches(4.86), Inches(5.55), Inches(1.10))
tf = tb.text_frame; tf.word_wrap = True
for idx, segs in enumerate([
    [("• 5 dB SNR: ", False, True), ("-0.2 dB → 10.2 dB", True, True), (" (+10.5 dB SI-SDR gain)", False, False)],
    [("• Quiet-part attenuation: ", False, True), ("-17.1 dB", True, True), ("   •   CPU time: ", False, False), ("0.43 s", True, True)],
]):
    p = tf.paragraphs[0] if idx == 0 else tf.add_paragraph()
    p.space_before = Pt(4 if idx else 0)
    add_rich_line(p, segs, font_size=14)

add_audio_button(s12, asset("audio_before.wav"), 7.15, 6.12, size=0.50, label="Before (Noisy)", label_color=RED)
add_audio_button(s12, asset("audio_after.wav"), 9.85, 6.12, size=0.50, label="After (Denoised)", label_color=BLUE)


# ==============================================================================
# SLIDE 13: FUTURE WORK
# ==============================================================================
s13 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s13, "Future Work", 13)

fw_items = [
    ("1. Automated Disease Classification",
     [("Add on-device ", False, False), ("wheeze, crackle & normal", True, True), (" classification on top of cleaned spectrograms.", False, False)]),
    ("2. Bluetooth Low Energy (BLE)",
     [("Replace Wi-Fi SoftAP with ", False, False), ("BLE audio streaming", True, True), (" for longer battery life and seamless pairing.", False, False)]),
    ("3. Clinical Hospital Trials",
     [("Evaluate sensitivity and ", False, False), ("physician usability", True, True), (" across real patients in local clinics.", False, False)]),
    ("4. Custom PCB Miniaturization",
     [("Integrate ", False, False), ("ESP32-S3, INMP441 & charger", True, True), (" onto a single compact circular PCB.", False, False)]),
]
for i, (ftitle, fsegs) in enumerate(fw_items):
    col = i % 2
    row = i // 2
    x = 0.70 + col * 6.10
    y = 1.35 + row * 2.75
    add_card(s13, x, y, 5.80, 2.35, ftitle, title_color=DARK_BLUE)
    tb = s13.shapes.add_textbox(Inches(x + 0.25), Inches(y + 0.75), Inches(5.30), Inches(1.30))
    tf = tb.text_frame; tf.word_wrap = True
    add_rich_line(tf.paragraphs[0], fsegs, font_size=16)


# ==============================================================================
# SLIDE 14: REFERENCES
# ==============================================================================
s14 = prs.slides.add_slide(BLANK_LAYOUT)
add_header_footer(s14, "References", 14)

refs = [
    "[1] A. Bohadana et al., \"Fundamentals of lung auscultation,\" New England Journal of Medicine, 2014.",
    "[2] Q. Zhang et al., \"SPRSound: Open-source SJTU paediatric respiratory sound database,\" IEEE TBioCAS, 2022.",
    "[3] O. Ronneberger et al., \"U-Net: Convolutional networks for biomedical image segmentation,\" MICCAI, 2015.",
    "[4] M. Zauli et al., \"Exploring microphone technologies for digital auscultation devices,\" Micromachines, 2023.",
    "[5] Y. Ephraim & D. Malah, \"Speech enhancement using MMSE short-time spectral amplitude estimator,\" IEEE TASSP, 1984.",
    "[6] S. B. Shuvo et al., \"A self-attention-driven deep denoiser model for real-time lung sound denoising,\" BSPC, 2025.",
    "[7] S. N. Ali et al., \"End-to-end deep learning framework for real-time denoising of heart sounds,\" IEEE Access, 2023.",
    "[8] Espressif Systems, \"ESP32-S3 Technical Reference Manual,\" 2024; ONNX Runtime Mobile, 2024.",
]
add_card(s14, 0.55, 1.15, 12.23, 5.75)
tb = s14.shapes.add_textbox(Inches(0.85), Inches(1.40), Inches(11.65), Inches(5.30))
tf = tb.text_frame; tf.word_wrap = True
for idx, ref_txt in enumerate(refs):
    p = tf.paragraphs[0] if idx == 0 else tf.add_paragraph()
    p.space_before = Pt(8 if idx else 0)
    r = p.add_run()
    r.text = ref_txt
    r.font.name = FONT_NAME
    r.font.size = Pt(14)
    r.font.color.rgb = BLACK


# ==============================================================================
# SLIDE 15: THANK YOU
# ==============================================================================
s15 = prs.slides.add_slide(BLANK_LAYOUT)
bar = s15.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0), Inches(0), Inches(13.333), Inches(0.12))
bar.fill.solid(); bar.fill.fore_color.rgb = BLUE; bar.line.fill.background()

add_picture_fit(s15, fig("kuet_logo.jpeg"), 6.07, 1.10, 1.20, 1.05)

tb = s15.shapes.add_textbox(Inches(1.5), Inches(2.55), Inches(10.333), Inches(1.2))
tf = tb.text_frame; tf.word_wrap = True
p = tf.paragraphs[0]; p.alignment = PP_ALIGN.CENTER
r = p.add_run(); r.text = "Thank You!"
r.font.name = FONT_NAME; r.font.size = Pt(46); r.font.bold = True; r.font.color.rgb = DARK_BLUE

p2 = tf.add_paragraph(); p2.alignment = PP_ALIGN.CENTER; p2.space_before = Pt(14)
add_rich_line(p2, [("Questions & Discussion", True, True)], font_size=22, align=PP_ALIGN.CENTER)

tb2 = s15.shapes.add_textbox(Inches(1.5), Inches(4.80), Inches(10.333), Inches(1.2))
tf2 = tb2.text_frame; tf2.word_wrap = True
p3 = tf2.paragraphs[0]
add_rich_line(p3, [
    ("Mehrab Hossen Sakal (2207066)   •   Md. Abu Sufian (2207072)", False, False)
], font_size=15, align=PP_ALIGN.CENTER)
p4 = tf2.add_paragraph(); p4.space_before = Pt(6)
add_rich_line(p4, [
    ("Department of Computer Science and Engineering, KUET", False, False)
], font_size=14, align=PP_ALIGN.CENTER)

prs.save(OUT_PPTX)
print(f"Saved presentation ({len(prs.slides)} slides): {OUT_PPTX}")
