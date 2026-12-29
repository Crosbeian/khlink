namespace KhLink {
    // Keep the consent and stop actions native keyboard-accessible controls.
    // Only their surfaces are custom drawn. Coordinates below are 96-DPI units.
    public sealed partial class SkydiveShare {
        static readonly Color Ink=Color.FromArgb(18,32,48), Slate=Color.FromArgb(34,51,70),
            Mint=Color.FromArgb(108,232,206), Muted=Color.FromArgb(176,194,213),
            Raised=Color.FromArgb(52,72,94), White=Color.FromArgb(244,248,253), Coral=Color.FromArgb(255,161,166);
        const string ShareScreenLabel="Share screen";
        const string StopSharingLabel="Stop sharing";
        const string ExpandLabel="Show sharing details";
        const string DismissLabel="Got it";
        readonly SkyButton details = new SkyButton { Visible=false, AccessibleName=ExpandLabel };
        readonly SkyButton micSettings = new SkyButton { Visible=false, Text="Mic helper", AccessibleName="Mic helper for this phone" };
        Process micManager;
        readonly SkyButton picker = new SkyButton { ScreenChoice=true };
        readonly ContextMenuStrip monitors = new ContextMenuStrip { BackColor=Slate, ForeColor=White, ShowImageMargin=false, ShowCheckMargin=true, Renderer=new ToolStripProfessionalRenderer(new DarkMenu()) };
        // The stock hover color is pale blue, unreadable under white text.
        sealed class DarkMenu : ProfessionalColorTable {
            public override Color MenuItemSelected { get { return Raised; } }
            public override Color MenuItemBorder { get { return Raised; } }
            public override Color MenuBorder { get { return Raised; } }
            public override Color ToolStripDropDownBackground { get { return Slate; } }
            public override Color ImageMarginGradientBegin { get { return Slate; } }
            public override Color ImageMarginGradientMiddle { get { return Slate; } }
            public override Color ImageMarginGradientEnd { get { return Slate; } }
            public override Color CheckBackground { get { return Mint; } }
            public override Color CheckSelectedBackground { get { return Mint; } }
        }
        int selectedScreen;
        readonly Label badge = new Label { TextAlign=ContentAlignment.MiddleCenter };
        readonly Label note = new Label();
        readonly Label countdown = new Label { TextAlign=ContentAlignment.MiddleCenter, ForeColor=Muted };
        void UpdateCountdown(long elapsed) {
            if(granted) return;
            long seconds=Math.Max(0L,(ConsentMs-elapsed+999)/1000);
            string remaining="Expires in "+seconds+" s";
            if(countdown.Text==remaining) return;
            countdown.ForeColor=seconds<=10 ? Coral : Muted;
            countdown.Text=remaining;
        }
        float density=1;
        bool expanded, canSpeak, activeVoice;
        int inputPeak;
        readonly int[] trail=new int[12];
        // Only expose a quantized peak to the UI. No audio buffers or extra
        // animation timers on the captured desktop.
        void Meter(byte[] block) {
            int peak=0;
            for(int i=0;i<block.Length;i+=2)
                peak=Math.Max(peak,Math.Abs((int)BitConverter.ToInt16(block,i)));
            int value=Math.Min(9,(int)Math.Sqrt(peak/210.0));
            if(value>Volatile.Read(ref inputPeak)) Interlocked.Exchange(ref inputPeak,value);
        }
        int displayNumber;
        Rectangle work;
        Point? drag;
        int Px(int value) { return (int)Math.Round(value*density); }

        static GraphicsPath RoundBox(Rectangle rect, int radius) {
            var p=new GraphicsPath();
            int d=2*radius;
            p.AddArc(rect.Left,rect.Top,d,d,180,90);
            p.AddArc(rect.Right-d,rect.Top,d,d,270,90);
            p.AddArc(rect.Right-d,rect.Bottom-d,d,d,0,90);
            p.AddArc(rect.Left,rect.Bottom-d,d,d,90,90);
            p.CloseFigure();
            return p;
        }
        static void Tile(Graphics g, Rectangle rect, int radius, Color color) {
            using(var path=RoundBox(rect,radius))
            using(var brush=new SolidBrush(color)) g.FillPath(brush,path);
        }
        sealed class SkyButton : Button {
            public bool Arrow, Open, Stop, ScreenChoice, IconOnly;
            public Color Around=Ink;
            public SkyButton() {
                DoubleBuffered=true; Cursor=Cursors.Hand;
                FlatStyle=FlatStyle.Flat; FlatAppearance.BorderSize=0;
                UseVisualStyleBackColor=false;
                BackColor=Slate; ForeColor=White;
            }
            protected override void OnPaint(PaintEventArgs e) {
                var g=e.Graphics;
                g.Clear(Around);
                g.SmoothingMode=SmoothingMode.AntiAlias;
                if(!Enabled && !Arrow && !ScreenChoice && !IconOnly) {
                    // Waiting or unavailable, clearly not the thing to press.
                    Tile(g,ClientRectangle,Math.Max(6,Height/3),Around==Ink ? Slate : Raised);
                    TextRenderer.DrawText(g,Text,Font,ClientRectangle,Muted,TextFormatFlags.HorizontalCenter|
                        TextFormatFlags.VerticalCenter|TextFormatFlags.NoPrefix|TextFormatFlags.SingleLine);
                    return;
                }
                bool hot=ClientRectangle.Contains(PointToClient(Cursor.Position));
                int r=Math.Max(6,Height/3);
                var fill=hot && Capture ? ControlPaint.Dark(BackColor,.12f) :
                    hot ? ControlPaint.Light(BackColor,.12f) : BackColor;
                Tile(g,ClientRectangle,r,fill);
                var rect=ClientRectangle;
                if (Arrow || ScreenChoice) {
                    if(ScreenChoice) {
                        rect.Inflate(-Height/3,0);
                        rect.Width-=Height;
                        TextRenderer.DrawText(g,Text,Font,rect,ForeColor,
                            TextFormatFlags.VerticalCenter|TextFormatFlags.NoPrefix|TextFormatFlags.SingleLine|TextFormatFlags.EndEllipsis);
                    }
                    float centerX=ScreenChoice ? Width-Height*.55f : Width*.5f;
                    float y=Height*.50f, h=Height*.07f*(Open ? -1 : 1);
                    using(var pen=new Pen(ForeColor,Math.Max(1.6f,Height*.05f))) {
                        pen.StartCap=pen.EndCap=LineCap.Round;
                        g.DrawLines(pen,new[]{new PointF(centerX-Height*.14f,y-h),new PointF(centerX,y+h),new PointF(centerX+Height*.14f,y-h)});
                    }
                } else {
                    if (Stop) {
                        int side=IconOnly ? Height*2/5 : Height/4;
                        Tile(g,new Rectangle(IconOnly ? (Width-side)/2 : Height/3,(Height-side)/2,side,side),Math.Max(1,side/4),ForeColor);
                        rect.X+=Height/2; rect.Width-=Height/2;
                    }
                    if(!IconOnly) TextRenderer.DrawText(g,Text,Font,rect,ForeColor,
                        TextFormatFlags.HorizontalCenter|TextFormatFlags.VerticalCenter|TextFormatFlags.NoPrefix|TextFormatFlags.SingleLine);
                }
                if(Focused && ShowFocusCues) ControlPaint.DrawFocusRectangle(g,Rectangle.Inflate(ClientRectangle,-4,-4),ForeColor,BackColor);
            }
        }

        sealed class SkySwitch : CheckBox {
            public SkySwitch() {
                SetStyle(ControlStyles.UserPaint|ControlStyles.OptimizedDoubleBuffer,true);
                AutoSize=false; Cursor=Cursors.Hand; ForeColor=White;
            }
            protected override void OnCheckedChanged(EventArgs e) { base.OnCheckedChanged(e); Invalidate(); }
            protected override void OnPaint(PaintEventArgs e) {
                var g=e.Graphics;
                g.Clear(Ink); g.SmoothingMode=SmoothingMode.AntiAlias;
                int h=Height*5/9, w=h*9/5, top=(Height-h)/2;
                Tile(g,new Rectangle(Width-w,top,w,h),h/2,Checked ? Mint : Color.FromArgb(72,91,110));
                int pad=Math.Max(2,h/8);
                using(var brush=new SolidBrush(Checked ? Ink : White))
                    g.FillEllipse(brush,Width-(Checked ? h : w)+pad,top+pad,h-2*pad,h-2*pad);
                int status=Math.Min(Height,Width/6);
                TextRenderer.DrawText(g,Text,Font,new Rectangle(0,0,Width-w-pad*3-status,Height),ForeColor,
                    TextFormatFlags.NoPadding|TextFormatFlags.VerticalCenter|TextFormatFlags.EndEllipsis|TextFormatFlags.SingleLine);
                TextRenderer.DrawText(g,Checked ? "On" : "Off",Font,
                    new Rectangle(Width-w-pad*2-status,0,status,Height),Checked ? Mint : Muted,
                    TextFormatFlags.HorizontalCenter|TextFormatFlags.NoPadding|TextFormatFlags.VerticalCenter|TextFormatFlags.SingleLine);
                if(Focused && ShowFocusCues) ControlPaint.DrawFocusRectangle(g,ClientRectangle,White,Ink);
            }
        }

        void Card(int w,int h) {
            ClientSize = new Size(Px(w),Px(h));
            var old=Region;
            using(var path=RoundBox(ClientRectangle,Px(granted && !expanded ? 14 : 18))) Region=new Region(path);
            if(old!=null) old.Dispose();
            Invalidate();
        }
        protected override void OnPaint(PaintEventArgs e) {
            base.OnPaint(e);
            var g=e.Graphics;
            g.SmoothingMode=SmoothingMode.AntiAlias;
            using(var edge=new Pen(Color.FromArgb(57,78,97),Math.Max(1,density)))
            using(var path=RoundBox(new Rectangle(0,0,Width-1,Height-1),Px(granted && !expanded ? 14 : 18))) g.DrawPath(edge,path);
            g.ScaleTransform(density,density);
            if(granted && !expanded) {
                using(var pen=new Pen(Mint,1.7f)) {
                    pen.StartCap=pen.EndCap=LineCap.Round;
                    if(activeVoice) {
                        for(int i=0;i<5;i++) {
                            float h=1+trail[trail.Length-5+i]*.85f;
                            g.DrawLine(pen,12+4*i,17-h,12+4*i,17+h);
                        }
                    } else {
                        using(var outline=RoundBox(new Rectangle(11,10,17,11),2)) g.DrawPath(pen,outline);
                        g.DrawLine(pen,19,21,19,24);
                        g.DrawLine(pen,15,24,23,24);
                    }
                }
                return;
            }
            // A screen mark and a live connection light remain visible even
            // when the user collapses the permission and draft controls.
            int x=granted ? 16 : 22, y=granted ? 14 : 20;
            Tile(g,new Rectangle(x,y,36,36),12,Color.FromArgb(25,61,74));
            using(var pen=new Pen(Mint,1.75f)) {
                using(var outline=RoundBox(new Rectangle(x+8,y+10,20,13),3)) g.DrawPath(pen,outline);
                g.DrawLine(pen,x+18,y+23,x+18,y+26);
                g.DrawLine(pen,x+13,y+26,x+23,y+26);
            }
            if (granted && expanded) {
                using(var line=new Pen(Slate)) g.DrawLine(line,16,84,354,84);
                if(control) Tile(g,new Rectangle(18,(canSpeak ? 136 : 94)+29,334,70),11,Slate);
            }
            if(granted && activeVoice) {
                using(var pen=new Pen(Mint,2.6f)) {
                    pen.StartCap=pen.EndCap=LineCap.Round;
                    for(int i=0;i<trail.Length;i++) {
                        int left=294+i*5;
                        g.DrawLine(pen,left,62-trail[i],left,63+trail[i]);
                    }
                }
            }
            g.ResetTransform();
            using(var font=new Font("Segoe UI",Px(17),FontStyle.Bold,GraphicsUnit.Pixel))
                TextRenderer.DrawText(g,"Skydive",font,new Rectangle(Px(x+46),Px(y),Px(80),Px(36)),White,
                    TextFormatFlags.NoPadding|TextFormatFlags.VerticalCenter|TextFormatFlags.SingleLine);
            if(granted) {
                using(var dot=new SolidBrush(Mint)) g.FillEllipse(dot,Px(139),Px(29),Px(6),Px(6));
                TextRenderer.DrawText(g,"Sharing",Font,new Rectangle(Px(151),Px(14),Px(50),Px(36)),Mint,
                    TextFormatFlags.NoPadding|TextFormatFlags.VerticalCenter|TextFormatFlags.SingleLine);
            }
        }

        void SetupCard(string code) {
            AutoScaleMode = AutoScaleMode.None;
            FormBorderStyle = FormBorderStyle.None;
            StartPosition = FormStartPosition.CenterScreen;
            TopMost = true;
            MaximizeBox = MinimizeBox = false;
            DoubleBuffered = true;
            BackColor=Ink; ForeColor=White;
            using(var g=CreateGraphics()) density=Math.Max(1f, g.DpiX/96f);
            Font=new Font("Segoe UI",Px(13),GraphicsUnit.Pixel);
            int extra=identity==null ? 0 : 46;
            Card(430,391+extra);
            foreach(var label in new[]{ info, route, note }) {
                label.ForeColor=Muted; label.BackColor=Ink;
                label.TextAlign=ContentAlignment.MiddleLeft;
            }
            badge.Text=code.Substring(0,3)+" "+code.Substring(3);
            badge.ForeColor=Mint; badge.BackColor=Slate;
            badge.Font=new Font("Consolas",Px(19),FontStyle.Bold,GraphicsUnit.Pixel);
            Place(badge,285,20,121,36);
            Place(countdown,160,20,118,36);
            UpdateCountdown(0);
            using(var path=RoundBox(badge.ClientRectangle,Px(10))) badge.Region=new Region(path);
            info.Text="Check the code on your phone. Until you disconnect,\nit can see all windows and alerts on this screen.";
            Place(info,22,66,384,48);
            var choices=displays.Select((d,i) => "Screen "+(i+1)+"     "+d.Bounds.Width+" × "+d.Bounds.Height+
                (d.Primary ? "     Main display" : "")).ToArray();
            selectedScreen=Math.Max(0,Array.FindIndex(displays,d=>d.Primary));
            picker.Text=choices[selectedScreen];
            monitors.Font=Font;
            for(int i=0;i<choices.Length;i++) {
                int index=i;
                var option=new ToolStripMenuItem(choices[i]) { Checked=i==selectedScreen, ForeColor=White };
                option.Click += delegate {
                    ((ToolStripMenuItem)monitors.Items[selectedScreen]).Checked=false;
                    selectedScreen=index;
                    option.Checked=true;
                    picker.Text=choices[index];
                    RefreshRetention();
                };
                monitors.Items.Add(option);
            }
            picker.Click += delegate { monitors.Show(picker,0,picker.Height); };
            picker.Disposed += delegate { monitors.Dispose(); };
            Place(picker,24,118,382,38);
            Place(enable,24,165,382,38);
            Place(mic,24,208,382,38);
            const string cable="Set the Skydive mic to CABLE Output.\nKeep other apps off this virtual mic.";
            route.Text=cable;
            bool offer=identity!=null && SkydiveTrust.OffersMic(MicHost);
            EventHandler hint=delegate {
                if(!granted) route.Text=!offer || !enable.Checked || !mic.Checked ? cable : remember.Checked ?
                    "Windows will ask once to enable the mic helper.\nSet the Skydive mic to CABLE Output." :
                    "Select Remember this phone for remote mic control.\nSet the Skydive mic to CABLE Output.";
            };
            enable.CheckedChanged+=hint; mic.CheckedChanged+=hint; remember.CheckedChanged+=hint;
            Place(route,22,250,386,54);
            if(identity!=null) {
                remember.Text="Remember this phone "+identity.Substring(0,8)+" · fixed screen";
                remember.AccessibleDescription="Only for this display and resolution.";
                Place(remember,24,251,382,38);
                Place(keepScreens,24,294,382,38);
                Position(route,22,298,386,54);
                remember.CheckedChanged+=delegate { RefreshRetention(); };
            }
            Place(cancel,128,327+extra,120,42);
            Place(allow,260,327+extra,146,42);
            picker.TabIndex=0; enable.TabIndex=1; mic.TabIndex=2; remember.TabIndex=3;
            keepScreens.TabIndex=4; cancel.TabIndex=5; allow.TabIndex=6;
            allow.AccessibleName=ShareScreenLabel;
            allow.BackColor=Mint; allow.ForeColor=Ink;
            Place(forget,0,0,110,36);
            forget.ForeColor=Coral;
            Place(details,0,0,36,36);
            Place(micSettings,0,0,0,0);
            micSettings.Click+=delegate {
                if(!expanded || !Valid() || !CanRequestListen()) return;
                try {
                    if(micManager!=null && !micManager.HasExited) {
                        micManager.Refresh();
                        if(micManager.MainWindowHandle!=IntPtr.Zero) {
                            ShowWindow(micManager.MainWindowHandle,9); // SW_RESTORE
                            SetForegroundWindow(micManager.MainWindowHandle);
                        }
                        return;
                    }
                    // Only this local button opens the normal, non-elevated
                    // manager. Never launch it in response to a phone request.
                    if(micManager!=null) micManager.Dispose();
                    micManager=Process.Start(ManagerStartInfo(trust.Id));
                } catch { note.Text="Cannot open the mic helper. Check the connector."; }
            };
            Disposed+=delegate {if(micManager!=null) micManager.Dispose();};
            details.Arrow=true;
            details.Click += delegate { Expand(!expanded); };
            draft.BorderStyle=BorderStyle.None;
            draft.Font=Font; draft.BackColor=Slate; draft.ForeColor=White;
            draft.TextChanged += delegate {
                if(control && draft.Width>0) draft.ScrollBars=TextRenderer.MeasureText(draft.Text,draft.Font,
                    new Size(draft.Width,Int32.MaxValue),TextFormatFlags.WordBreak|TextFormatFlags.NoPrefix).Height > draft.Height
                    ? ScrollBars.Vertical : ScrollBars.None;
            };
            Place(draft,0,0,0,0);
            note.Visible=false; Place(note,0,0,0,0);
            CancelButton=cancel;
        }

        [DllImport("user32.dll")] static extern bool SetForegroundWindow(IntPtr window);
        void RefreshRetention() {
            if(priorGrant==null || granted) return;
            var d=displays[selectedScreen];
            bool add=remember.Checked && !SkydiveTrust.Profiles(identity).Any(p=>
                p.Matches(p.Identity,d.DeviceName,d.Bounds,SkydiveTrust.HardwareId(d.DeviceName)));
            keepScreens.Checked=false;
            keepScreens.Visible=add;
            int more=add ? 40 : 0;
            Position(route,22,298+more,386,54);
            Position(cancel,128,373+more,120,42);
            Position(allow,260,373+more,146,42);
            Card(430,437+more);
        }
        static ProcessStartInfo ManagerStartInfo(string grantId) {
            var script=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "khLink","connector","scripts","skydive-share.ps1");
            return new ProcessStartInfo(Path.Combine(Environment.SystemDirectory,@"WindowsPowerShell\v1.0\powershell.exe"),
                "-NoProfile -NonInteractive -STA -WindowStyle Hidden -File \""+script+"\" -ManageTrust -SelectedGrant "+Guid.Parse(grantId).ToString("D")) {
                UseShellExecute=false, CreateNoWindow=true, WorkingDirectory=Environment.SystemDirectory };
        }
        void Position(Control item,int x,int y,int w,int h) {
            item.SetBounds(Px(x),Px(y),Px(w),Px(h));
        }
        void MoveCard(int x,int y) {
            Location=new Point(Math.Max(work.Left,Math.Min(work.Right-Width,x)),
                Math.Max(work.Top,Math.Min(work.Bottom-Height,y)));
        }
        protected override void OnMouseDown(MouseEventArgs e) {
            base.OnMouseDown(e);
            if(granted && e.Button==MouseButtons.Left && e.Y<Px(84)) {
                drag=e.Location; Capture=true;
            }
        }
        protected override void OnMouseMove(MouseEventArgs e) {
            base.OnMouseMove(e);
            if(drag.HasValue && Capture && e.Button==MouseButtons.Left) {
                var p=Cursor.Position;
                MoveCard(p.X-drag.Value.X,p.Y-drag.Value.Y);
            }
        }
        protected override void OnMouseUp(MouseEventArgs e) {
            drag=null; Capture=false;
            base.OnMouseUp(e);
        }
        void ShowSharedCard(Screen display, bool allowVoice) {
            SuspendLayout();
            countdown.Visible=false;
            work=display.WorkingArea;
            displayNumber=Array.FindIndex(displays,d => d.DeviceName==display.DeviceName)+1;
            density=Math.Min(density,Math.Min(work.Width/370f,work.Height/340f));
            badge.Visible=keepScreens.Visible=remember.Visible=route.Visible=picker.Visible=enable.Visible=allow.Visible=false;
            cancel.Text=StopSharingLabel; cancel.Stop=true;
            cancel.BackColor=Color.FromArgb(66,43,58); cancel.ForeColor=Coral;
            cancel.AccessibleName=StopSharingLabel;
            var hints=new ToolTip();
            hints.SetToolTip(cancel,StopSharingLabel);
            hints.SetToolTip(details,"Sharing details");
            Disposed+=delegate { hints.Dispose(); };
            details.Visible=true;
            Position(info,15,49,274,27);
            info.Font=new Font("Segoe UI",Px(12),GraphicsUnit.Pixel);
            canSpeak=allowVoice;
            mic.Text="Use phone mic";
            mic.CheckedChanged += delegate {
                voiceAllowed=mic.Checked;
                if (!voiceAllowed) { listenRequested=false; listen=null; CancelMicRequest(); }
                UpdateBanner();
            };
            draft.Text="";
            note.Font=info.Font;
            note.Text="If enabled, the mic helper stops Skydive on disconnect.";
            Expand(false);
            // Reserve all three maximized-window caption buttons at this DPI.
            // Manual dragging still uses the entire work area.
            int inset=Math.Max(Px(150),3*SystemInformation.CaptionButtonSize.Width+Px(10));
            MoveCard(work.Right-Width-inset,work.Top+Px(8));
            ResumeLayout(false);
            UpdateBanner();
        }
        void Expand(bool show) {
            int right=Right;
            expanded=show;
            info.Visible=show;
            cancel.IconOnly=!show;
            if (show) {
                Position(cancel,201,14,110,36);
                Position(details,319,14,36,36);
            } else {
                Position(details,36,3,28,28);
                Position(cancel,67,3,28,28);
            }
            details.Open=show;
            details.AccessibleName=show ? "Hide sharing details" : ExpandLabel;
            details.Invalidate();
            int top=94;
            mic.Visible=show && canSpeak;
            bool manage=trust!=null && control && canSpeak && trust.Control && trust.Voice;
            micSettings.Visible=show && manage;
            if(canSpeak) {
                Position(mic,18,top,manage ? 210 : 332,36);
                if(manage) Position(micSettings,238,top,114,36);
                top+=42;
            }
            route.Visible=draft.Visible=show && control;
            if(control) {
                route.Text="Draft from phone"; route.ForeColor=White;
                Position(route,16,top,330,26);
                Position(draft,28,top+38,314,52);
                top+=105;
            }
            note.Visible=show;
            Position(note,15,top,340,28);
            top+=30;
            forget.Visible=show && trust!=null;
            badge.Visible=show && trust!=null;
            if(trust!=null) {
                badge.Region=null;
                badge.BackColor=Ink; badge.ForeColor=Muted; badge.Font=info.Font;
                badge.TextAlign=ContentAlignment.MiddleLeft;
                badge.Text="Remembered phone   "+identity.Substring(0,8);
                Position(badge,15,top,210,36);
                Position(forget,238,top,114,36);
                top+=39;
            }
            Card(show ? 370 : 99,show ? top+13 : 34);
            MoveCard(right-Width,Top);
        }
        void UpdateBanner() {
            bool wasActive=activeVoice;
            activeVoice=transmitting && voiceAllowed;
            int peak=Interlocked.Exchange(ref inputPeak,0);
            if(activeVoice || wasActive) {
                bool changed=wasActive!=activeVoice;
                for(int i=0;i<trail.Length;i++) {
                    int next=!activeVoice ? 0 : i==trail.Length-1 ? peak : trail[i+1];
                    if(trail[i]!=next) changed=true;
                    trail[i]=next;
                }
                if(changed) Invalidate(expanded ? new Rectangle(Px(290),Px(50),Px(65),Px(26)) : new Rectangle(0,0,Px(35),Height));
            }
            micSettings.Enabled=voiceAllowed;
            string voice=activeVoice ? "Phone mic live" : !voiceAllowed ? "Mic off" :
                helperMissing ? "Enable mic helper" :
                listen=="restricted" ? "Mic restricted" : listen=="confirm" ? "Awaiting approval" :
                listen=="manual" ? "Not listening" : listen=="starting" ? "Starting mic" : "Mic ready";
            string line="Screen "+displayNumber+"  ·  "+(control ? "Control" : "View only")+"  ·  "+voice;
            // Don't create screen deltas on idle timer ticks.
            if (info.Text!=line) {
                info.ForeColor=activeVoice ? Mint : Muted;
                info.Text=line;
                AccessibleDescription="Sharing, "+line;
            }
        }

        [DllImport("dwmapi.dll")] static extern int DwmSetWindowAttribute(IntPtr window,int attribute,ref int value,int size);
        [DllImport("shell32.dll",CharSet=CharSet.Unicode)] static extern int SetCurrentProcessExplicitAppUserModelID(string id);
        [DllImport("uxtheme.dll",CharSet=CharSet.Unicode)] static extern int SetWindowTheme(IntPtr window,string app,string ids);

        // A normal window with the same surfaces as the consent card.
        class SkyWindow : Form {
            protected readonly float density;
            protected int Px(int value) { return (int)Math.Round(value*density); }
            protected SkyWindow(string title) {
                AutoScaleMode=AutoScaleMode.None;
                Text=title; BackColor=Ink; ForeColor=White;
                FormBorderStyle=FormBorderStyle.FixedSingle;
                MaximizeBox=false; DoubleBuffered=true;
                using(var g=CreateGraphics()) density=Math.Max(1f,g.DpiX/96f);
                Font=new Font("Segoe UI",Px(13),GraphicsUnit.Pixel);
                try {
                    Icon=Icon.ExtractAssociatedIcon(Path.Combine(Environment.GetFolderPath(
                        Environment.SpecialFolder.LocalApplicationData),"khLink","kh-link-desktop.exe"));
                } catch(IOException) {} catch(ArgumentException) {}
            }
            protected override void OnHandleCreated(EventArgs e) {
                base.OnHandleCreated(e);
                // Older Windows versions ignore these and keep a light caption.
                int dark=1, caption=ColorTranslator.ToWin32(Ink);
                try {
                    DwmSetWindowAttribute(Handle,20,ref dark,4);
                    DwmSetWindowAttribute(Handle,35,ref caption,4);
                } catch(DllNotFoundException) {}
            }
            protected T Put<T>(Control parent,T item,int x,int y,int w,int h) where T : Control {
                item.SetBounds(Px(x),Px(y),Px(w),Px(h));
                parent.Controls.Add(item);
                return item;
            }
            protected Label Say(Control parent,string text,int size,Color color,int x,int y,int w,int h) {
                return Put(parent,new Label {Text=text,ForeColor=color,BackColor=parent.BackColor,UseMnemonic=false,
                    Font=new Font("Segoe UI",Px(size),size>=16 ? FontStyle.Bold : FontStyle.Regular,GraphicsUnit.Pixel),
                    TextAlign=ContentAlignment.MiddleLeft},x,y,w,h);
            }
        }
        sealed class SkyTile : Panel {
            public bool Phone;
            public SkyTile() { DoubleBuffered=true; BackColor=Slate; }
            protected override void OnPaintBackground(PaintEventArgs e) {
                var g=e.Graphics;
                g.Clear(Ink); g.SmoothingMode=SmoothingMode.AntiAlias;
                float unit=Font.Size/13f;
                Tile(g,new Rectangle(0,0,Width-1,Height-1),(int)(12*unit),Slate);
                if(!Phone) return;
                g.ScaleTransform(unit,unit);
                using(var pen=new Pen(Mint,1.6f)) {
                    pen.StartCap=pen.EndCap=LineCap.Round;
                    using(var outline=RoundBox(new Rectangle(18,19,14,24),4)) g.DrawPath(pen,outline);
                    g.DrawLine(pen,23,38,27,38);
                }
                g.ResetTransform();
            }
        }
        sealed class SkyDot : Control {
            Color fill=Muted;
            public Color Fill { set { if(fill!=value) { fill=value; Invalidate(); } } }
            public SkyDot() { DoubleBuffered=true; TabStop=false; }
            protected override void OnPaint(PaintEventArgs e) {
                e.Graphics.Clear(Slate); e.Graphics.SmoothingMode=SmoothingMode.AntiAlias;
                using(var brush=new SolidBrush(fill)) e.Graphics.FillEllipse(brush,0,0,Width-1,Height-1);
            }
        }
        // Replaces the stock message boxes. Closing it is always "no".
        sealed class SkyDialog : SkyWindow {
            SkyDialog(string title,string body,string ok,bool danger) : base("khLink") {
                ShowInTaskbar=MinimizeBox=false;
                StartPosition=FormStartPosition.CenterParent;
                int width=Px(352);
                var text=Say(this,body,13,Muted,24,56,352,20);
                text.TextAlign=ContentAlignment.TopLeft;
                text.Height=TextRenderer.MeasureText(body,text.Font,new Size(width,Int32.MaxValue),TextFormatFlags.WordBreak|TextFormatFlags.NoPrefix).Height+Px(4);
                Say(this,title,16,White,24,20,352,28);
                int top=text.Bottom+Px(20);
                var yes=Put(this,new SkyButton {Text=ok,DialogResult=DialogResult.OK},264,0,112,38);
                yes.Top=top;
                if(danger) { yes.BackColor=Color.FromArgb(94,48,62); yes.ForeColor=Coral; }
                else { yes.BackColor=Mint; yes.ForeColor=Ink; }
                if(danger || ok!=DismissLabel) {
                    var no=Put(this,new SkyButton {Text="Cancel",DialogResult=DialogResult.Cancel},144,0,108,38);
                    no.Top=top; CancelButton=no; ActiveControl=no;
                } else CancelButton=yes;
                ClientSize=new Size(Px(400),top+Px(38+24));
            }
            public static bool Ask(IWin32Window owner,string title,string body,string ok,bool danger) {
                using(var dialog=new SkyDialog(title,body,ok,danger)) return dialog.ShowDialog(owner)==DialogResult.OK;
            }
        }
        const string PairingSteps="1. On your phone, open Skydive and tap Reconnect to PC.\n"+
            "2. Check that both devices show the same code.\n"+
            "3. Select Remember this phone, then Share screen.";

        // The local place to see, extend and revoke phones, and to switch the
        // shared helper. Every action sits on the phone it applies to, so a
        // changed list can never redirect a click to a different phone.
        sealed class SkyManager : SkyWindow {
            readonly string host, only;
            readonly SkyDot dot=new SkyDot();
            readonly SkyTile helper=new SkyTile();
            readonly Label state, note, count;
            readonly SkyButton action=new SkyButton {Around=Slate};
            readonly Panel list=new Panel {AutoScroll=true};
            readonly SkyButton add=new SkyButton {Text="Add phone"};
            SkydiveTrust[] rows;
            bool working;
            internal SkyManager(string micHost,string selected) : base("khLink · Skydive phone access") {
                host=micHost; only=selected;
                StartPosition=FormStartPosition.CenterScreen;
                Say(this,"Phone access",18,White,24,20,300,28);
                Say(this,"Manage which phones can use Skydive on this PC.",12,Muted,24,48,412,20);
                helper.Font=Font;
                Put(this,helper,24,84,412,84);
                Put(helper,dot,18,24,9,9);
                state=Say(helper,"Mic helper",14,White,36,15,250,26);
                note=Say(helper,"",12,Muted,36,42,272,28);
                note.TextAlign=ContentAlignment.TopLeft;
                Put(helper,action,316,25,80,34);
                Say(this,String.IsNullOrEmpty(only) ? "Authorised phones" : "Phone sharing this screen",13,White,24,184,240,28);
                count=Say(this,"",12,Muted,336,184,100,28);
                count.TextAlign=ContentAlignment.MiddleRight;
                Put(this,list,24,216,412,64);
                Put(this,add,24,0,412,40);
                action.Click+=delegate { SwitchHelper(); };
                add.Click+=delegate { SkyDialog.Ask(this,"Add phone",PairingSteps,DismissLabel,false); };
                RefreshHelper();
                RefreshPhones();
            }
            protected override void OnHandleCreated(EventArgs e) {
                base.OnHandleCreated(e);
                try { SetWindowTheme(list.Handle,"DarkMode_Explorer",null); } catch(DllNotFoundException) {}
            }
            string HelperState() { try { return SkydiveTrust.MicState(host); } catch { return ""; } }
            void Helper(Color light,string text,string button,bool primary) {
                dot.Fill=light; note.Text=text;
                action.Visible=button!=null;
                action.Enabled=!working;
                action.Text=button ?? "";
                action.AccessibleName=button+" mic helper";
                action.BackColor=primary ? Mint : Raised;
                action.ForeColor=primary ? Ink : White;
            }
            void RefreshHelper() {
                if(working) return;
                switch(HelperState()) {
                    case "ready": Helper(Mint,"Running. Approved phones can start the mic.",SwitchOffText,false); break;
                    case "stopped": Helper(Muted,"Installed. Not running this session.","Start",true); break;
                    case "off": Helper(Muted,"Off. Start the mic on this PC.","Enable",true); break;
                    case "update": Helper(Mint,"Update available. Windows will ask once.","Update",true); break;
                    case "missing": Helper(Muted,"Remote listening uses your allowance.\nWindows will ask once to enable it.","Enable",true); break;
                    default: Helper(Coral,"Mic helper missing. Update khLink.",null,false); break;
                }
                note.Height=Px(note.Text.Contains("\n") ? 36 : 20);
            }
            const string SwitchOffText="Disable";
            void SwitchHelper() {
                if(working) return;
                var now=HelperState();
                if(now=="ready") {
                    try { MicService.SetDisabled(true); } catch { note.Text="Could not disable the helper. Try again."; return; }
                    RefreshHelper();
                    return;
                }
                EnableHelper(now);
            }
            void EnableHelper(string now) {
                bool asks=now=="missing" || now=="update";
                if(now=="update" && SkydiveTrust.Sharing()) {
                    SkyDialog.Ask(this,"Stop sharing first","Your phone is using Skydive. Disconnect before updating. The current session is still active.",DismissLabel,false); return;
                }
                if(asks && !SkydiveTrust.CanElevate()) {
                    SkyDialog.Ask(this,"Administrator required","The mic helper needs a Windows administrator account. On this standard account, start the microphone in Skydive on the PC.",DismissLabel,false); return;
                }
                working=true;
                Helper(Muted,asks ? "Choose Yes in the Windows prompt." : "Starting…",asks ? "Waiting" : "Starting",false);
                // The prompt and the installer take a while. Keep the window alive.
                var worker=new Thread(new ThreadStart(delegate {
                    string failure=null;
                    try { if(!SkydiveTrust.EnableOffered(host)) failure="Quit the old helper in the tray and retry."; }
                    catch(System.ComponentModel.Win32Exception e) {
                        failure=e.NativeErrorCode==1223 ? "Cancelled. No changes made." : "Could not start. Try again.";
                    } catch { failure="Could not start. Try again."; }
                    try { BeginInvoke(new Action(delegate {
                        working=false;
                        RefreshHelper();
                        if(failure!=null) { dot.Fill=Coral; note.Text=failure; held=DateTime.UtcNow.AddSeconds(8); }
                    })); } catch(InvalidOperationException) {}
                }));
                worker.IsBackground=true;
                worker.SetApartmentState(ApartmentState.STA);
                worker.Start();
            }
            DateTime held;
            static string Describe(SkydiveTrust grant) {
                var rights=(grant.Control ? grant.Voice ? "Control + mic" : "Control" : grant.Voice ? "View + mic" : "View only");
                return grant.FollowPrimary ? rights+" · Main display · "+grant.Created : rights+" · "+grant.Width+"×"+grant.Height;
            }
            internal void RefreshPhones() {
                var now=SkydiveTrust.ListedGrants(only);
                if(rows!=null && rows.Length==now.Length && rows.Zip(now,(a,b)=>a.Id==b.Id && a.SameScope(b)).All(same=>same)) return;
                rows=now;
                SuspendLayout(); list.SuspendLayout();
                foreach(var old in list.Controls.Cast<Control>().ToArray()) old.Dispose();
                list.AutoScrollPosition=Point.Empty;
                const int step=70;
                int shown=Math.Min(5,Math.Max(1,rows.Length)), width=rows.Length>5 ? 392 : 412;
                for(int i=0;i<rows.Length;i++) {
                    var grant=rows[i];
                    var row=Put(list,new SkyTile {Phone=true,Font=Font},0,i*step,width,62);
                    bool more=!grant.FollowPrimary;
                    Say(row,"Phone "+grant.Phone.Substring(0,8),13,White,48,10,164,22);
                    Say(row,Describe(grant),12,Muted,48,32,more ? width-48-180 : width-48-90,20).AutoEllipsis=true;
                    if(more) Put(row,new SkyButton {Text="Allow all",Around=Slate,BackColor=Raised},width-172,14,80,34)
                        .Click+=delegate { Extend(grant); };
                    var revoke=Put(row,new SkyButton {Text="Revoke",Around=Slate,ForeColor=Coral,BackColor=Raised,
                        AccessibleName="Revoke phone "+grant.Phone.Substring(0,8)},width-84,14,68,34);
                    revoke.Click+=delegate { Revoke(grant); };
                }
                if(rows.Length==0) {
                    var empty=Put(list,new SkyTile {Font=Font},0,0,412,62);
                    Say(empty,String.IsNullOrEmpty(only) ? "No saved phones. Select Add phone for instructions." :
                        "Permission expired. Reconnect from the phone.",13,Muted,18,10,376,42);
                }
                count.Text=rows.Length>1 ? rows.Length+" phones" : "";
                list.Height=Px(shown*step-8);
                add.Top=list.Bottom+Px(16);
                ClientSize=new Size(Px(460),add.Bottom+Px(24));
                list.ResumeLayout(); ResumeLayout();
            }
            void Changed() {
                RefreshPhones();
                SkyDialog.Ask(this,"Permissions changed","Permissions for this phone just changed. Check the updated list.",DismissLabel,false);
            }
            void Revoke(SkydiveTrust grant) {
                if(!SkyDialog.Ask(this,"Revoke phone "+grant.Phone.Substring(0,8)+"?",
                    "The phone will disconnect immediately. You must approve its next connection on this PC.","Revoke",true)) return;
                if(!grant.Forget()) { Changed(); return; }
                RefreshPhones();
            }
            void Extend(SkydiveTrust grant) {
                if(!grant.Bound()) { Changed(); return; }
                if(!SkyDialog.Ask(this,"Allow all for phone "+grant.Phone.Substring(0,8)+"?",
                    "While the PC is unlocked, this phone can\n\n"+
                    "· See the main display, even if you replace it\n"+
                    "· Control Skydive, send audio and start listening\n"+
                    "· Retry or resume tasks and use your allowance\n\n"+
                    "This replaces earlier display permissions. You can revoke access at any time.","Allow all",false)) return;
                SkydiveTrust next=null;
                try { next=grant.AuthorizePrimary(); } catch(TimeoutException) {}
                if(next==null) { Changed(); return; }
                RefreshPhones();
                var now=HelperState();
                if(now=="missing" || now=="stopped") EnableHelper(now);
            }
            internal void Sync() {
                if(!Visible || WindowState==FormWindowState.Minimized || !Enabled || Form.ActiveForm!=this) return;
                try { RefreshPhones(); if(DateTime.UtcNow>held) RefreshHelper(); }
                catch(IOException) {} catch(UnauthorizedAccessException) {}
            }
        }
        internal static void ShowManager(string micHost,string selected) {
            SetProcessDpiAwarenessContext(new IntPtr(-2));
            SetCurrentProcessExplicitAppUserModelID("vip.khlink.skydive");
            Application.EnableVisualStyles();
            using(var form=new SkyManager(micHost,selected))
            using(var refresh=new System.Windows.Forms.Timer { Interval=1800 }) {
                form.Activated+=delegate { form.Sync(); };
                refresh.Tick+=delegate { form.Sync(); };
                refresh.Start();
                Application.Run(form);
            }
        }
    }
}
