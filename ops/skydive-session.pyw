"""Windows local preview launcher. The short-lived QR stays in memory."""
from pathlib import Path
import json
import queue
import subprocess
import threading
import tkinter as tk
import os
import sys

ROOT = Path(__file__).resolve().parents[1]
BG = "#f4f6f9"

def run():
    window = tk.Tk()
    window.withdraw()
    window.title("khLink  /  Skydive")
    window.configure(bg=BG)
    window.resizable(False, False)
    events = queue.Queue()
    child = None
    def line(text, font=10, color="#54677d", bold=False):
        label = tk.Label(window, text=text, bg=BG, fg=color, justify="center",
                         font=("Segoe UI", font, "bold" if bold else "normal"))
        label.pack(padx=20, pady=4)
        return label
    tk.Frame(window, height=15, bg=BG).pack()
    line("khLink    /    WINDOWS", 9, "#316c9c", True)
    title = line("Skydive · Temporary connection", 16, "#132b40", True)
    details = line("Preparing a one-time code…")
    canvas = tk.Canvas(window, width=340, height=340, bg="white", highlightthickness=0)
    canvas.pack(pady=12)
    help_text = line("Approve sharing on this PC first. Access starts as view only.")
    def close():
        if child and child.poll() is None:
            try:
                child.stdin.close()
                child.wait(timeout=4)
            except (OSError, subprocess.TimeoutExpired):
                if child.poll() is None:
                    child.terminate()
        window.destroy()
    button = tk.Button(window, text="Cancel connection", font=("Segoe UI", 10), relief="flat",
                       bg="#deebf5", fg="#214d72", padx=26, pady=6, command=close)
    button.pack(pady=(9, 20))
    window.protocol("WM_DELETE_WINDOW", close)
    check = "--check" in sys.argv
    if not check:
        window.deiconify()
    def collect():
        for raw in child.stdout:
            if raw.startswith(b"preview "):
                events.put(json.loads(raw[8:]))
        events.put({"status":"eof"})
    def handle():
        while not events.empty():
            data = events.get_nowait()
            if "rows" in data:
                rows = data["rows"]
                n = len(rows)
                side = min(7, max(3, 385 // (n + 8)))
                size = side * (n + 8)
                image = tk.PhotoImage(width=n+8, height=n+8)
                image.put("white", to=(0, 0, n+8, n+8))
                image.put(" ".join("{"+" ".join("#0b1926" if c=="1" else "white" for c in row)+"}" for row in rows), to=(4, 4))
                canvas.image = image.zoom(side)
                canvas.configure(width=size, height=size)
                canvas.create_image(0, 0, image=canvas.image, anchor="nw")
                if check:
                    import cv2
                    import numpy as np
                    import hashlib
                    buf = canvas.image.data(format="png") if hasattr(canvas.image, "data") else window.tk.call(str(canvas.image), "data", "-format", "png")
                    pixels = cv2.imdecode(np.frombuffer(buf, dtype=np.uint8), cv2.IMREAD_GRAYSCALE)
                    value, _, _ = cv2.QRCodeDetector().detectAndDecode(pixels)
                    assert value and hashlib.sha256(value.encode()).hexdigest()==data["digest"]
                    print("QR render and roundtrip OK", size, "px")
                    window.passed = True
                    close()
                    return
                details.configure(text="Connect your phone to the same network as this PC.\nIn khLink, open Skydive, then Other ways to connect\nand choose Scan to share.")
                help_text.configure(text="Only scan with your own phone. The code lasts 5 minutes.\nSharing begins after you approve it on this PC.")
                continue
            status = data.get("status")
            if status == "checked":
                continue
            canvas.delete("all")
            canvas.image = None
            canvas.pack_forget()
            if status == "connected":
                title.configure(text="Phone connected")
                details.configure(text="Check that the codes match on both devices.\nChoose a screen and permissions on this PC.")
                button.configure(text="Disconnect")
                help_text.configure(text="Closing this window ends sharing.\nStop Skydive tasks and the mic separately.")
            elif status in ("closed","expired"):
                close()
                return
            else:
                title.configure(text="Connection failed")
                details.configure(text="Check the network and connector dependencies,\nthen reopen this window.")
                help_text.configure(text="Your account connection has not changed.")
                button.configure(text="Close")
                if check:
                    close()
                    return
        window.after(100, handle)
    try:
        env = dict(os.environ)
        env["NODE_PATH"] = str(Path(env["LOCALAPPDATA"]) / "khLink/connector/node_modules")
        args = ["node.exe", str(ROOT / "ops/skydive-session.cjs")]
        if check:
            args.append("--check")
        child = subprocess.Popen(args, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                                 cwd=ROOT, env=env, creationflags=subprocess.CREATE_NO_WINDOW)
        threading.Thread(target=collect, daemon=True).start()
    except OSError:
        events.put({"status":"error"})
    if check:
        window.after(25000, close)
    window.after(100, handle)
    window.mainloop()
    if check and not getattr(window, "passed", False):
        raise SystemExit(1)

if __name__ == "__main__":
    run()
