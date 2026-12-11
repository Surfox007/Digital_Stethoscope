import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
import matplotlib.patches as patches

def draw_wire(ax, pts, color, lw=2.4):
    xs, ys = zip(*pts)
    ax.plot(xs, ys, color=color, linewidth=lw, solid_capstyle='round', solid_joinstyle='round', zorder=2)

def draw_pad(ax, x, y, r=0.075, fc='#E0C068', ec='#333333'):
    ax.add_patch(patches.Circle((x, y), r, facecolor=fc, edgecolor=ec, linewidth=0.9, zorder=4))

def generate_circuit_diagram(filename_prefix="spondon_circuit_diagram"):
    fig, ax = plt.subplots(figsize=(11, 9.2), dpi=300)
    ax.set_xlim(0.2, 11.4)
    ax.set_ylim(0.1, 9.6)
    ax.set_aspect('equal')
    ax.axis('off')
    fig.patch.set_facecolor('white')

    # ==========================================
    # 1. INMP441 I2S MEMS MICROPHONE (Top-Left)
    # ==========================================
    mic_cx, mic_cy, mic_r = 2.4, 7.7, 1.05
    ax.add_patch(patches.Circle((mic_cx, mic_cy), mic_r, facecolor='#1F2428', edgecolor='#111111', lw=1.8, zorder=3))
    # Acoustic port ring
    ax.add_patch(patches.Circle((mic_cx, mic_cy), 0.34, facecolor='#C8A951', edgecolor='#8A6D1C', lw=1.2, zorder=4))
    ax.add_patch(patches.Circle((mic_cx, mic_cy), 0.17, facecolor='#2A2A2A', edgecolor='none', zorder=5))
    ax.text(mic_cx, mic_cy + mic_r + 0.28, "INMP441\nI2S Microphone", ha='center', va='bottom',
            fontsize=11, fontweight='bold', color='#111111')

    # INMP441 Pins (Right: VDD, GND, L/R | Left: SD, WS, SCK)
    inmp_right = {'VDD': (3.22, 8.20), 'GND': (3.22, 7.70), 'L/R': (3.22, 7.20)}
    inmp_left  = {'SD':  (1.58, 8.20), 'WS':  (1.58, 7.70), 'SCK': (1.58, 7.20)}

    for label, (px, py) in inmp_right.items():
        draw_pad(ax, px, py)
        ax.text(px - 0.14, py, label, ha='right', va='center', fontsize=8.5, fontweight='bold', color='white', zorder=5)
    for label, (px, py) in inmp_left.items():
        draw_pad(ax, px, py)
        ax.text(px + 0.14, py, label, ha='left', va='center', fontsize=8.5, fontweight='bold', color='white', zorder=5)

    # ==========================================
    # 2. ESP32-S3 MICROCONTROLLER (Top-Right)
    # ==========================================
    esp_x, esp_y, esp_w, esp_h = 6.9, 4.7, 2.7, 4.2
    ax.add_patch(patches.FancyBboxPatch((esp_x, esp_y), esp_w, esp_h, boxstyle="round,pad=0.06,rounding_size=0.14",
                                        facecolor='#1E1E1E', edgecolor='#000000', lw=1.8, zorder=3))
    # RF Shield / Module on ESP32-S3
    ax.add_patch(patches.Rectangle((esp_x + 0.55, esp_y + 2.15), 1.6, 1.55, facecolor='#B0B5BA', edgecolor='#555555', lw=1.0, zorder=4))
    ax.text(esp_x + esp_w/2, esp_y + 2.92, "ESP32-S3\nWROOM", ha='center', va='center', fontsize=8.5, fontweight='bold', color='#222222', zorder=5)
    # Dual USB-C Ports
    ax.add_patch(patches.Rectangle((esp_x + 0.45, esp_y - 0.12), 0.55, 0.35, facecolor='#CCCCCC', edgecolor='#444444', lw=1.0, zorder=4))
    ax.add_patch(patches.Rectangle((esp_x + 1.70, esp_y - 0.12), 0.55, 0.35, facecolor='#CCCCCC', edgecolor='#444444', lw=1.0, zorder=4))
    ax.text(esp_x + esp_w/2, esp_y + esp_h + 0.22, "ESP32-S3 DevKit", ha='center', va='bottom',
            fontsize=11.5, fontweight='bold', color='#111111')

    # ESP32-S3 Left Header Pins
    esp_left_pins = [
        ('3V3',    8.20),
        ('GND',    7.70),
        ('GND',    7.20),
        ('GPIO 4', 6.70),
        ('GPIO 5', 6.20),
        ('GPIO 6', 5.70),
    ]
    esp_left_coords = {}
    for idx, (label, py) in enumerate(esp_left_pins):
        px = esp_x + 0.18
        draw_pad(ax, px, py)
        key = f"{label}_{idx}" if label == 'GND' else label
        esp_left_coords[key] = (px, py)
        ax.text(px - 0.28, py + 0.12, label, ha='right', va='bottom', fontsize=8.5, fontweight='bold', color='#111111', zorder=5)

    # ESP32-S3 Right Header Pins
    esp_right_pins = {'GND': (esp_x + esp_w - 0.18, 8.20), '5V': (esp_x + esp_w - 0.18, 7.70)}
    for label, (px, py) in esp_right_pins.items():
        draw_pad(ax, px, py)
        ax.text(px + 0.28, py + 0.12, label, ha='left', va='bottom', fontsize=8.5, fontweight='bold', color='#111111', zorder=5)

    # ==========================================
    # 3. CA-033T USB-C CHARGER (Middle-Left)
    # ==========================================
    chg_x, chg_y, chg_w, chg_h = 0.85, 3.15, 2.5, 1.65
    ax.add_patch(patches.FancyBboxPatch((chg_x, chg_y), chg_w, chg_h, boxstyle="round,pad=0.04,rounding_size=0.08",
                                        facecolor='#1565C0', edgecolor='#0D47A1', lw=1.6, zorder=3))
    # USB-C port on left
    ax.add_patch(patches.Rectangle((chg_x - 0.22, chg_y + 0.50), 0.38, 0.65, facecolor='#CCCCCC', edgecolor='#444444', lw=1.0, zorder=4))
    ax.text(chg_x + 1.05, chg_y + chg_h/2, "CA-033T\nCharger", ha='center', va='center', fontsize=10, fontweight='bold', color='white', zorder=5)

    chg_pads = {
        'OUT+': (chg_x + chg_w - 0.16, 4.50),
        'B+':   (chg_x + chg_w - 0.16, 4.15),
        'B-':   (chg_x + chg_w - 0.16, 3.80),
        'OUT-': (chg_x + chg_w - 0.16, 3.45),
    }
    for label, (px, py) in chg_pads.items():
        draw_pad(ax, px, py)
        ax.text(px - 0.16, py, label, ha='right', va='center', fontsize=8, fontweight='bold', color='white', zorder=5)

    # ==========================================
    # 4. POWER SWITCH (Middle-Center)
    # ==========================================
    sw_x, sw_y, sw_w, sw_h = 4.65, 4.25, 1.15, 0.50
    ax.add_patch(patches.FancyBboxPatch((sw_x, sw_y), sw_w, sw_h, boxstyle="round,pad=0.02,rounding_size=0.05",
                                        facecolor='#424242', edgecolor='#111111', lw=1.5, zorder=3))
    ax.add_patch(patches.Rectangle((sw_x + 0.35, sw_y + 0.12), 0.45, 0.26, facecolor='#111111', zorder=4))
    ax.text(sw_x + sw_w/2, sw_y + sw_h + 0.15, "Power Switch", ha='center', va='bottom', fontsize=10, fontweight='bold', color='#111111')
    sw_left  = (sw_x, 4.50)
    sw_right = (sw_x + sw_w, 4.50)

    # ==========================================
    # 5. 3.7V LI-ION BATTERY (Bottom-Left)
    # ==========================================
    bat_x, bat_y, bat_w, bat_h = 2.85, 0.90, 1.95, 1.85
    ax.add_patch(patches.FancyBboxPatch((bat_x, bat_y), bat_w, bat_h, boxstyle="round,pad=0.04,rounding_size=0.10",
                                        facecolor='#2176D2', edgecolor='#124E8C', lw=1.6, zorder=3))
    ax.text(bat_x + bat_w/2, bat_y + bat_h/2 - 0.1, "3.7V Li-Ion\nBattery", ha='center', va='center', fontsize=10.5, fontweight='bold', color='white', zorder=5)
    bat_neg = (3.55, bat_y + bat_h)
    bat_pos = (4.15, bat_y + bat_h)
    draw_pad(ax, bat_neg[0], bat_neg[1], r=0.06, fc='#BDBDBD')
    draw_pad(ax, bat_pos[0], bat_pos[1], r=0.06, fc='#BDBDBD')
    ax.text(bat_neg[0], bat_neg[1] - 0.22, "−", ha='center', va='center', fontsize=12, fontweight='bold', color='white', zorder=5)
    ax.text(bat_pos[0], bat_pos[1] - 0.22, "+", ha='center', va='center', fontsize=12, fontweight='bold', color='white', zorder=5)

    # ==========================================
    # 6. MT3608 BOOST CONVERTER (Bottom-Right)
    # ==========================================
    bst_x, bst_y, bst_w, bst_h = 7.0, 1.15, 2.7, 1.80
    ax.add_patch(patches.FancyBboxPatch((bst_x, bst_y), bst_w, bst_h, boxstyle="round,pad=0.04,rounding_size=0.08",
                                        facecolor='#1565C0', edgecolor='#0D47A1', lw=1.6, zorder=3))
    ax.text(bst_x + bst_w/2, bst_y + bst_h/2, "MT3608\nBoost Converter\n(5V Out)", ha='center', va='center',
            fontsize=9.5, fontweight='bold', color='white', zorder=5)

    bst_pads = {
        'IN+':  (bst_x + 0.18, bst_y + bst_h - 0.22),
        'IN-':  (bst_x + 0.18, bst_y + 0.22),
        'OUT+': (bst_x + bst_w - 0.18, bst_y + bst_h - 0.22),
        'OUT-': (bst_x + bst_w - 0.18, bst_y + 0.22),
    }
    for label, (px, py) in bst_pads.items():
        draw_pad(ax, px, py)
        offset = 0.16 if 'IN' in label else -0.16
        ha = 'left' if 'IN' in label else 'right'
        ax.text(px + offset, py, label, ha=ha, va='center', fontsize=8, fontweight='bold', color='white', zorder=5)

    # ==========================================
    # 7. WIRING (STRICTLY ORTHOGONAL, ZERO CROSSINGS)
    # ==========================================
    # INMP441 Right -> ESP32-S3 Left (Straight horizontal)
    draw_wire(ax, [inmp_right['VDD'], esp_left_coords['3V3']],   '#D32F2F')  # Red (3V3)
    draw_wire(ax, [inmp_right['GND'], esp_left_coords['GND_1']], '#111111')  # Black (GND)
    draw_wire(ax, [inmp_right['L/R'], esp_left_coords['GND_2']], '#111111')  # Black (L/R -> GND)

    # INMP441 Left -> ESP32-S3 Left (Nested non-crossing L-routes below mic)
    draw_wire(ax, [inmp_left['SCK'], (1.20, 7.20), (1.20, 6.20), (5.55, 6.20), (5.55, 6.70), esp_left_coords['GPIO 4']], '#1976D2')  # Blue (SCK -> GPIO 4)
    draw_wire(ax, [inmp_left['WS'],  (0.95, 7.70), (0.95, 5.90), (5.80, 5.90), (5.80, 6.20), esp_left_coords['GPIO 5']], '#2E7D32')  # Green (WS -> GPIO 5)
    draw_wire(ax, [inmp_left['SD'],  (0.70, 8.20), (0.70, 5.60), (6.05, 5.60), (6.05, 5.70), esp_left_coords['GPIO 6']], '#F9A825')  # Yellow (SD -> GPIO 6)

    # Power Stage: CA-033T -> Switch -> MT3608
    draw_wire(ax, [chg_pads['OUT+'], sw_left], '#D32F2F')
    draw_wire(ax, [sw_right, (6.45, 4.50), (6.45, bst_pads['IN+'][1]), bst_pads['IN+']], '#D32F2F')

    # Battery Connections: CA-033T B+/B- -> Battery +/-
    draw_wire(ax, [chg_pads['B+'], (bat_pos[0], chg_pads['B+'][1]), bat_pos], '#D32F2F')
    draw_wire(ax, [chg_pads['B-'], (bat_neg[0], chg_pads['B-'][1]), bat_neg], '#111111')

    # CA-033T OUT- -> MT3608 IN- (Routed cleanly under battery)
    draw_wire(ax, [chg_pads['OUT-'], (3.19, 3.05), (2.30, 3.05), (2.30, 0.45), (6.45, 0.45), (6.45, bst_pads['IN-'][1]), bst_pads['IN-']], '#111111')

    # MT3608 Output -> ESP32-S3 Right Header (Nested non-crossing vertical rails)
    draw_wire(ax, [bst_pads['OUT+'], (10.30, bst_pads['OUT+'][1]), (10.30, esp_right_pins['5V'][1]),  esp_right_pins['5V']],  '#EF6C00')  # Orange (5V)
    draw_wire(ax, [bst_pads['OUT-'], (10.75, bst_pads['OUT-'][1]), (10.75, esp_right_pins['GND'][1]), esp_right_pins['GND']], '#111111')  # Black (GND)

    # Save publication-ready formats
    plt.tight_layout()
    plt.savefig(f"{filename_prefix}.png", dpi=300, bbox_inches='tight', facecolor='white')
    plt.savefig(f"{filename_prefix}.pdf", bbox_inches='tight', facecolor='white')
    plt.savefig(f"{filename_prefix}.svg", bbox_inches='tight', facecolor='white')
    plt.close(fig)

if __name__ == "__main__":
    generate_circuit_diagram()
