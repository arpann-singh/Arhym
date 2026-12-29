using System;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Threading;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Effects;
using System.Windows.Shapes;
using System.Windows.Threading;

namespace ArhymInstaller
{
    public class Program
    {
        [STAThread]
        public static void Main(string[] args)
        {
            Application app = new Application();
            InstallerWindow win = new InstallerWindow();
            app.Run(win);
        }
    }

    public class InstallerWindow : Window
    {
        private Grid _pageHost;
        private Border _pageWelcome;
        private Border _pageOptions;
        private Border _pageProgress;
        private Border _pageDone;

        private TextBox _dirBox;
        private CheckBox _chkDesktop;
        private CheckBox _chkStartMenu;
        private CheckBox _chkLaunch;

        private Border _progressFill;
        private TextBlock _progressStatus;
        private TextBlock _progressPct;
        private DispatcherTimer _progressTimer;
        private double _simProgress = 0.0;
        private string _installedDir;

        private static readonly Color BgObsidian = Color.FromRgb(10, 11, 14);
        private static readonly Color CardFill = Color.FromRgb(17, 20, 23);
        private static readonly Color CardInner = Color.FromRgb(23, 27, 31);
        private static readonly Color AccentEmerald = Color.FromRgb(29, 215, 134);
        private static readonly Color AccentSoft = Color.FromArgb(64, 29, 215, 134);
        private static readonly Color TextPrimary = Color.FromRgb(244, 246, 248);
        private static readonly Color TextMuted = Color.FromRgb(154, 162, 172);

        public InstallerWindow()
        {
            Title = "Arhym 2.1 Setup";
            Width = 720;
            Height = 490;
            WindowStartupLocation = WindowStartupLocation.CenterScreen;
            WindowStyle = WindowStyle.None;
            AllowsTransparency = true;
            Background = Brushes.Transparent;
            ResizeMode = ResizeMode.NoResize;

            _installedDir = System.IO.Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "Programs\\Arhym"
            );

            BuildUi();
            Loaded += delegate { AnimateFadeIn(this); };
        }

        private void BuildUi()
        {
            Border outer = new Border();
            outer.CornerRadius = new CornerRadius(24);
            outer.Margin = new Thickness(14);
            outer.Background = new SolidColorBrush(CardFill);
            outer.BorderThickness = new Thickness(1.2);
            outer.BorderBrush = new LinearGradientBrush(
                Color.FromArgb(140, 29, 215, 134),
                Color.FromArgb(45, 255, 255, 255),
                45.0
            );
            outer.Effect = new DropShadowEffect
            {
                Color = Colors.Black,
                BlurRadius = 24,
                ShadowDepth = 4,
                Opacity = 0.65
            };

            Grid root = new Grid();
            root.RowDefinitions.Add(new RowDefinition { Height = new GridLength(56) });
            root.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });

            // Ambient radial glow in background
            Border glow = new Border();
            glow.CornerRadius = new CornerRadius(24);
            glow.IsHitTestVisible = false;
            RadialGradientBrush rg = new RadialGradientBrush(
                Color.FromArgb(36, 29, 215, 134),
                Colors.Transparent
            );
            rg.Center = new Point(0.82, 0.12);
            rg.GradientOrigin = new Point(0.82, 0.12);
            rg.RadiusX = 0.65;
            rg.RadiusY = 0.65;
            glow.Background = rg;
            Grid.SetRowSpan(glow, 2);
            root.Children.Add(glow);

            // Top Draggable Header
            Grid header = new Grid();
            header.Background = Brushes.Transparent;
            header.MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e)
            {
                if (e.LeftButton == MouseButtonState.Pressed) DragMove();
            };

            StackPanel brandRow = new StackPanel();
            brandRow.Orientation = Orientation.Horizontal;
            brandRow.VerticalAlignment = VerticalAlignment.Center;
            brandRow.Margin = new Thickness(24, 0, 0, 0);

            Border badge = new Border();
            badge.Width = 30;
            badge.Height = 30;
            badge.CornerRadius = new CornerRadius(15);
            badge.Background = new SolidColorBrush(AccentEmerald);
            badge.Child = CreateLogoMark(16, BgObsidian);
            brandRow.Children.Add(badge);

            TextBlock titleTxt = new TextBlock();
            titleTxt.Text = "Arhym 2.1 Installer";
            titleTxt.Foreground = new SolidColorBrush(TextPrimary);
            titleTxt.FontFamily = new FontFamily("Segoe UI Semibold");
            titleTxt.FontSize = 14;
            titleTxt.VerticalAlignment = VerticalAlignment.Center;
            titleTxt.Margin = new Thickness(10, 0, 0, 0);
            brandRow.Children.Add(titleTxt);

            header.Children.Add(brandRow);

            // Window Min / Close Pills
            StackPanel winBtns = new StackPanel();
            winBtns.Orientation = Orientation.Horizontal;
            winBtns.HorizontalAlignment = HorizontalAlignment.Right;
            winBtns.VerticalAlignment = VerticalAlignment.Center;
            winBtns.Margin = new Thickness(0, 0, 18, 0);

            Button minBtn = CreateHeaderButton("—", delegate { WindowState = WindowState.Minimized; });
            minBtn.Margin = new Thickness(0, 0, 8, 0);
            Button closeBtn = CreateHeaderButton("✕", delegate { Close(); });
            winBtns.Children.Add(minBtn);
            winBtns.Children.Add(closeBtn);
            header.Children.Add(winBtns);

            Grid.SetRow(header, 0);
            root.Children.Add(header);

            // Page Host
            _pageHost = new Grid();
            _pageHost.Margin = new Thickness(28, 4, 28, 26);
            Grid.SetRow(_pageHost, 1);

            _pageWelcome = BuildWelcomePage();
            _pageOptions = BuildOptionsPage();
            _pageProgress = BuildProgressPage();
            _pageDone = BuildDonePage();

            _pageOptions.Visibility = Visibility.Collapsed;
            _pageProgress.Visibility = Visibility.Collapsed;
            _pageDone.Visibility = Visibility.Collapsed;

            _pageHost.Children.Add(_pageWelcome);
            _pageHost.Children.Add(_pageOptions);
            _pageHost.Children.Add(_pageProgress);
            _pageHost.Children.Add(_pageDone);

            root.Children.Add(_pageHost);
            outer.Child = root;
            Content = outer;
        }

        private Border BuildWelcomePage()
        {
            Border wrap = new Border();
            Grid g = new Grid();
            g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            g.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
            g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

            // Hero Greeting
            StackPanel hero = new StackPanel();
            hero.Margin = new Thickness(0, 4, 0, 16);

            TextBlock h1 = new TextBlock();
            h1.Text = "Your Sound, Your Rhythm";
            h1.Foreground = new SolidColorBrush(TextPrimary);
            h1.FontFamily = new FontFamily("Segoe UI Bold");
            h1.FontSize = 26;
            hero.Children.Add(h1);

            TextBlock sub = new TextBlock();
            sub.Text = "Native Windows 11 media controls, ultra-fast startup, floating glass navigation, and seamless multi-device sync.";
            sub.Foreground = new SolidColorBrush(TextMuted);
            sub.FontFamily = new FontFamily("Segoe UI");
            sub.FontSize = 13.5;
            sub.TextWrapping = TextWrapping.Wrap;
            sub.Margin = new Thickness(0, 6, 0, 0);
            hero.Children.Add(sub);

            Grid.SetRow(hero, 0);
            g.Children.Add(hero);

            // Message from Developer Card
            Border devCard = new Border();
            devCard.CornerRadius = new CornerRadius(18);
            devCard.Background = new SolidColorBrush(CardInner);
            devCard.BorderThickness = new Thickness(1);
            devCard.BorderBrush = new SolidColorBrush(AccentSoft);
            devCard.Padding = new Thickness(20, 16, 20, 16);
            devCard.VerticalAlignment = VerticalAlignment.Center;

            StackPanel devStack = new StackPanel();
            TextBlock devEyebrow = new TextBlock();
            devEyebrow.Text = "MESSAGE FROM THE DEVELOPER";
            devEyebrow.Foreground = new SolidColorBrush(AccentEmerald);
            devEyebrow.FontFamily = new FontFamily("Segoe UI Semibold");
            devEyebrow.FontSize = 11;
            devStack.Children.Add(devEyebrow);

            TextBlock devMsg = new TextBlock();
            devMsg.Text = "\"Arhym was crafted for listeners who want pure, lag-free music without ads, clutter, or compromise—built to feel effortless on both Windows and Android. Thank you for making Arhym part of your daily rhythm.\"";
            devMsg.Foreground = new SolidColorBrush(TextPrimary);
            devMsg.FontFamily = new FontFamily("Segoe UI");
            devMsg.FontSize = 13.5;
            devMsg.LineHeight = 20;
            devMsg.TextWrapping = TextWrapping.Wrap;
            devMsg.Margin = new Thickness(0, 8, 0, 10);
            devStack.Children.Add(devMsg);

            TextBlock devSig = new TextBlock();
            devSig.Text = "— Arpan · Creator of Arhym";
            devSig.Foreground = new SolidColorBrush(TextMuted);
            devSig.FontFamily = new FontFamily("Segoe UI Semibold");
            devSig.FontSize = 12;
            devStack.Children.Add(devSig);

            devCard.Child = devStack;
            Grid.SetRow(devCard, 1);
            g.Children.Add(devCard);

            // Bottom Actions
            Grid actions = new Grid();
            actions.Margin = new Thickness(0, 18, 0, 0);
            TextBlock verNote = new TextBlock();
            verNote.Text = "Arhym 2.1 · Windows x64";
            verNote.Foreground = new SolidColorBrush(TextMuted);
            verNote.FontSize = 12;
            verNote.VerticalAlignment = VerticalAlignment.Center;
            actions.Children.Add(verNote);

            Button nextBtn = CreateAccentButton("Get Started  →", delegate { SwitchPage(_pageWelcome, _pageOptions); });
            nextBtn.HorizontalAlignment = HorizontalAlignment.Right;
            actions.Children.Add(nextBtn);

            Grid.SetRow(actions, 2);
            g.Children.Add(actions);

            wrap.Child = g;
            return wrap;
        }

        private Border BuildOptionsPage()
        {
            Border wrap = new Border();
            Grid g = new Grid();
            g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            g.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
            g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

            StackPanel head = new StackPanel();
            head.Margin = new Thickness(0, 4, 0, 16);
            TextBlock h1 = new TextBlock();
            h1.Text = "Installation Setup";
            h1.Foreground = new SolidColorBrush(TextPrimary);
            h1.FontFamily = new FontFamily("Segoe UI Bold");
            h1.FontSize = 24;
            head.Children.Add(h1);

            TextBlock sub = new TextBlock();
            sub.Text = "Choose where Arhym 2.1 will be installed and your preferred shortcuts.";
            sub.Foreground = new SolidColorBrush(TextMuted);
            sub.FontSize = 13;
            sub.Margin = new Thickness(0, 4, 0, 0);
            head.Children.Add(sub);
            Grid.SetRow(head, 0);
            g.Children.Add(head);

            StackPanel body = new StackPanel();
            body.VerticalAlignment = VerticalAlignment.Center;

            TextBlock locLbl = new TextBlock();
            locLbl.Text = "INSTALL LOCATION";
            locLbl.Foreground = new SolidColorBrush(AccentEmerald);
            locLbl.FontFamily = new FontFamily("Segoe UI Semibold");
            locLbl.FontSize = 11;
            locLbl.Margin = new Thickness(0, 0, 0, 8);
            body.Children.Add(locLbl);

            Grid dirRow = new Grid();
            dirRow.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            dirRow.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

            Border dirBoxWrap = new Border();
            dirBoxWrap.CornerRadius = new CornerRadius(12);
            dirBoxWrap.Background = new SolidColorBrush(CardInner);
            dirBoxWrap.BorderThickness = new Thickness(1);
            dirBoxWrap.BorderBrush = new SolidColorBrush(Color.FromArgb(45, 255, 255, 255));
            dirBoxWrap.Padding = new Thickness(12, 8, 12, 8);
            _dirBox = new TextBox();
            _dirBox.Text = _installedDir;
            _dirBox.Background = Brushes.Transparent;
            _dirBox.BorderThickness = new Thickness(0);
            _dirBox.Foreground = new SolidColorBrush(TextPrimary);
            _dirBox.FontFamily = new FontFamily("Segoe UI");
            _dirBox.FontSize = 13;
            _dirBox.VerticalContentAlignment = VerticalAlignment.Center;
            dirBoxWrap.Child = _dirBox;
            Grid.SetColumn(dirBoxWrap, 0);
            dirRow.Children.Add(dirBoxWrap);

            Button browseBtn = CreateSecondaryButton("Browse…", delegate { BrowseFolder(); });
            browseBtn.Margin = new Thickness(10, 0, 0, 0);
            Grid.SetColumn(browseBtn, 1);
            dirRow.Children.Add(browseBtn);
            body.Children.Add(dirRow);

            Border optsCard = new Border();
            optsCard.CornerRadius = new CornerRadius(16);
            optsCard.Background = new SolidColorBrush(CardInner);
            optsCard.BorderThickness = new Thickness(1);
            optsCard.BorderBrush = new SolidColorBrush(Color.FromArgb(30, 255, 255, 255));
            optsCard.Padding = new Thickness(18, 14, 18, 14);
            optsCard.Margin = new Thickness(0, 18, 0, 0);

            StackPanel chkStack = new StackPanel();
            _chkDesktop = CreateStyledCheckBox("Create Desktop shortcut", true);
            _chkStartMenu = CreateStyledCheckBox("Create Start Menu shortcut", true);
            _chkLaunch = CreateStyledCheckBox("Launch Arhym 2.1 right after installation", true);
            _chkDesktop.Margin = new Thickness(0, 0, 0, 10);
            _chkStartMenu.Margin = new Thickness(0, 0, 0, 10);
            chkStack.Children.Add(_chkDesktop);
            chkStack.Children.Add(_chkStartMenu);
            chkStack.Children.Add(_chkLaunch);
            optsCard.Child = chkStack;
            body.Children.Add(optsCard);

            Grid.SetRow(body, 1);
            g.Children.Add(body);

            Grid actions = new Grid();
            actions.Margin = new Thickness(0, 18, 0, 0);
            Button backBtn = CreateSecondaryButton("←  Back", delegate { SwitchPage(_pageOptions, _pageWelcome); });
            backBtn.HorizontalAlignment = HorizontalAlignment.Left;
            actions.Children.Add(backBtn);

            Button installBtn = CreateAccentButton("Install Arhym 2.1", delegate { StartInstall(); });
            installBtn.HorizontalAlignment = HorizontalAlignment.Right;
            actions.Children.Add(installBtn);

            Grid.SetRow(actions, 2);
            g.Children.Add(actions);

            wrap.Child = g;
            return wrap;
        }

        private Border BuildProgressPage()
        {
            Border wrap = new Border();
            StackPanel sp = new StackPanel();
            sp.VerticalAlignment = VerticalAlignment.Center;
            sp.Margin = new Thickness(20, 0, 20, 0);

            TextBlock h1 = new TextBlock();
            h1.Text = "Installing Arhym 2.1…";
            h1.Foreground = new SolidColorBrush(TextPrimary);
            h1.FontFamily = new FontFamily("Segoe UI Bold");
            h1.FontSize = 24;
            h1.HorizontalAlignment = HorizontalAlignment.Center;
            sp.Children.Add(h1);

            _progressStatus = new TextBlock();
            _progressStatus.Text = "Preparing installation files…";
            _progressStatus.Foreground = new SolidColorBrush(TextMuted);
            _progressStatus.FontSize = 13.5;
            _progressStatus.HorizontalAlignment = HorizontalAlignment.Center;
            _progressStatus.Margin = new Thickness(0, 8, 0, 24);
            sp.Children.Add(_progressStatus);

            Border track = new Border();
            track.Height = 10;
            track.CornerRadius = new CornerRadius(5);
            track.Background = new SolidColorBrush(CardInner);
            track.ClipToBounds = true;

            _progressFill = new Border();
            _progressFill.Height = 10;
            _progressFill.Width = 24;
            _progressFill.CornerRadius = new CornerRadius(5);
            _progressFill.HorizontalAlignment = HorizontalAlignment.Left;
            _progressFill.Background = new SolidColorBrush(AccentEmerald);
            track.Child = _progressFill;
            sp.Children.Add(track);

            _progressPct = new TextBlock();
            _progressPct.Text = "0%";
            _progressPct.Foreground = new SolidColorBrush(AccentEmerald);
            _progressPct.FontFamily = new FontFamily("Segoe UI Semibold");
            _progressPct.FontSize = 13;
            _progressPct.HorizontalAlignment = HorizontalAlignment.Center;
            _progressPct.Margin = new Thickness(0, 12, 0, 0);
            sp.Children.Add(_progressPct);

            wrap.Child = sp;
            return wrap;
        }

        private Border BuildDonePage()
        {
            Border wrap = new Border();
            Grid g = new Grid();
            g.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
            g.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });

            StackPanel center = new StackPanel();
            center.VerticalAlignment = VerticalAlignment.Center;
            center.HorizontalAlignment = HorizontalAlignment.Center;

            Border okBadge = new Border();
            okBadge.Width = 64;
            okBadge.Height = 64;
            okBadge.CornerRadius = new CornerRadius(32);
            okBadge.Background = new SolidColorBrush(Color.FromArgb(40, 29, 215, 134));
            okBadge.BorderThickness = new Thickness(1.5);
            okBadge.BorderBrush = new SolidColorBrush(AccentEmerald);
            TextBlock check = new TextBlock();
            check.Text = "✓";
            check.Foreground = new SolidColorBrush(AccentEmerald);
            check.FontSize = 28;
            check.FontWeight = FontWeights.Bold;
            check.HorizontalAlignment = HorizontalAlignment.Center;
            check.VerticalAlignment = VerticalAlignment.Center;
            okBadge.Child = check;
            center.Children.Add(okBadge);

            TextBlock h1 = new TextBlock();
            h1.Text = "Arhym 2.1 is Ready";
            h1.Foreground = new SolidColorBrush(TextPrimary);
            h1.FontFamily = new FontFamily("Segoe UI Bold");
            h1.FontSize = 26;
            h1.HorizontalAlignment = HorizontalAlignment.Center;
            h1.Margin = new Thickness(0, 18, 0, 6);
            center.Children.Add(h1);

            TextBlock sub = new TextBlock();
            sub.Text = "Installation completed cleanly. Enjoy your sound, your rhythm.";
            sub.Foreground = new SolidColorBrush(TextMuted);
            sub.FontSize = 13.5;
            sub.HorizontalAlignment = HorizontalAlignment.Center;
            center.Children.Add(sub);

            Grid.SetRow(center, 0);
            g.Children.Add(center);

            StackPanel btns = new StackPanel();
            btns.Orientation = Orientation.Horizontal;
            btns.HorizontalAlignment = HorizontalAlignment.Right;
            Button finishBtn = CreateAccentButton("Launch & Finish", delegate
            {
                string exe = System.IO.Path.Combine(_installedDir, "Arhym.exe");
                if (_chkLaunch.IsChecked == true && File.Exists(exe))
                {
                    Process.Start(new ProcessStartInfo(exe) { UseShellExecute = true });
                }
                Close();
            });
            btns.Children.Add(finishBtn);
            Grid.SetRow(btns, 1);
            g.Children.Add(btns);

            wrap.Child = g;
            return wrap;
        }

        private void StartInstall()
        {
            _installedDir = _dirBox.Text.Trim();
            if (string.IsNullOrEmpty(_installedDir))
            {
                _installedDir = System.IO.Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                    "Programs\\Arhym"
                );
            }

            SwitchPage(_pageOptions, _pageProgress);

            _simProgress = 0.04;
            _progressTimer = new DispatcherTimer();
            _progressTimer.Interval = TimeSpan.FromMilliseconds(90);
            _progressTimer.Tick += delegate
            {
                if (_simProgress < 0.92)
                {
                    _simProgress += (_simProgress < 0.5 ? 0.025 : 0.008);
                    UpdateProgress(_simProgress);
                }
            };
            _progressTimer.Start();

            bool addDesk = _chkDesktop.IsChecked == true;
            bool addStart = _chkStartMenu.IsChecked == true;
            string dir = _installedDir;

            Thread worker = new Thread(delegate()
            {
                string tempPayload = System.IO.Path.Combine(System.IO.Path.GetTempPath(), "Arhym-2.1-Payload.exe");
                try
                {
                    ExtractPayload(tempPayload);
                    Dispatcher.Invoke(new Action(delegate { _progressStatus.Text = "Installing Arhym audio & media engines…"; }));

                    string tasks = "";
                    if (addDesk && addStart) tasks = "desktopicon,startmenu";
                    else if (addDesk) tasks = "desktopicon";
                    else if (addStart) tasks = "startmenu";

                    string args = string.Format(
                        "/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /DIR=\"{0}\"{1}",
                        dir,
                        string.IsNullOrEmpty(tasks) ? " /TASKS=\"\"" : " /TASKS=\"" + tasks + "\""
                    );

                    ProcessStartInfo psi = new ProcessStartInfo(tempPayload, args);
                    psi.UseShellExecute = false;
                    psi.CreateNoWindow = true;
                    Process p = Process.Start(psi);
                    p.WaitForExit();

                    Dispatcher.Invoke(new Action(delegate
                    {
                        _progressTimer.Stop();
                        UpdateProgress(1.0);
                        _progressStatus.Text = "Finalizing shortcuts and preferences…";
                        if (p.ExitCode == 0)
                        {
                            SwitchPage(_pageProgress, _pageDone);
                        }
                        else
                        {
                            MessageBox.Show("Installation returned exit code " + p.ExitCode, "Arhym Setup", MessageBoxButton.OK, MessageBoxImage.Error);
                            SwitchPage(_pageProgress, _pageOptions);
                        }
                    }));
                }
                catch (Exception ex)
                {
                    Dispatcher.Invoke(new Action(delegate
                    {
                        _progressTimer.Stop();
                        MessageBox.Show("Installation failed: " + ex.Message, "Arhym Setup", MessageBoxButton.OK, MessageBoxImage.Error);
                        SwitchPage(_pageProgress, _pageOptions);
                    }));
                }
                finally
                {
                    try { if (File.Exists(tempPayload)) File.Delete(tempPayload); } catch { }
                }
            });
            worker.IsBackground = true;
            worker.Start();
        }

        private void UpdateProgress(double frac)
        {
            double clamped = Math.Max(0.0, Math.Min(1.0, frac));
            double maxW = 608.0;
            _progressFill.Width = Math.Max(16.0, maxW * clamped);
            _progressPct.Text = string.Format("{0}%", (int)(clamped * 100));
            if (clamped > 0.65 && clamped < 0.99)
                _progressStatus.Text = "Creating shortcuts and registering Arhym…";
        }

        private static void ExtractPayload(string targetPath)
        {
            Assembly asm = Assembly.GetExecutingAssembly();
            using (Stream src = asm.GetManifestResourceStream("Arhym-2.1-Payload.exe"))
            {
                if (src == null) throw new InvalidOperationException("Embedded installer payload missing.");
                using (FileStream dst = new FileStream(targetPath, FileMode.Create, FileAccess.Write))
                {
                    src.CopyTo(dst);
                }
            }
        }

        private void BrowseFolder()
        {
            System.Windows.Forms.FolderBrowserDialog dlg = new System.Windows.Forms.FolderBrowserDialog();
            dlg.Description = "Select Arhym 2.1 installation folder";
            dlg.SelectedPath = _dirBox.Text;
            if (dlg.ShowDialog() == System.Windows.Forms.DialogResult.OK && !string.IsNullOrEmpty(dlg.SelectedPath))
            {
                _dirBox.Text = System.IO.Path.Combine(dlg.SelectedPath, "Arhym");
            }
        }

        private void SwitchPage(Border from, Border to)
        {
            from.Visibility = Visibility.Collapsed;
            to.Opacity = 0;
            to.Visibility = Visibility.Visible;
            AnimateFadeIn(to);
        }

        private static void AnimateFadeIn(UIElement target)
        {
            DoubleAnimation anim = new DoubleAnimation(0.0, 1.0, TimeSpan.FromMilliseconds(220));
            target.BeginAnimation(OpacityProperty, anim);
        }

        private static Button CreateHeaderButton(string text, RoutedEventHandler onClick)
        {
            Button b = new Button();
            b.Content = text;
            b.Width = 28;
            b.Height = 28;
            b.Foreground = new SolidColorBrush(TextMuted);
            b.Background = new SolidColorBrush(Color.FromArgb(24, 255, 255, 255));
            b.BorderThickness = new Thickness(0);
            b.Cursor = Cursors.Hand;
            b.Click += onClick;
            ControlTemplate tpl = new ControlTemplate(typeof(Button));
            FrameworkElementFactory bd = new FrameworkElementFactory(typeof(Border));
            bd.SetValue(Border.CornerRadiusProperty, new CornerRadius(14));
            bd.SetValue(Border.BackgroundProperty, new TemplateBindingExtension(BackgroundProperty));
            FrameworkElementFactory cp = new FrameworkElementFactory(typeof(ContentPresenter));
            cp.SetValue(HorizontalAlignmentProperty, HorizontalAlignment.Center);
            cp.SetValue(VerticalAlignmentProperty, VerticalAlignment.Center);
            bd.AppendChild(cp);
            tpl.VisualTree = bd;
            b.Template = tpl;
            return b;
        }

        private static Button CreateAccentButton(string text, RoutedEventHandler onClick)
        {
            Button b = new Button();
            b.Content = text;
            b.Height = 42;
            b.Padding = new Thickness(24, 0, 24, 0);
            b.Foreground = new SolidColorBrush(BgObsidian);
            b.Background = new SolidColorBrush(AccentEmerald);
            b.FontFamily = new FontFamily("Segoe UI Semibold");
            b.FontSize = 13.5;
            b.BorderThickness = new Thickness(0);
            b.Cursor = Cursors.Hand;
            b.Click += onClick;
            ControlTemplate tpl = new ControlTemplate(typeof(Button));
            FrameworkElementFactory bd = new FrameworkElementFactory(typeof(Border));
            bd.SetValue(Border.CornerRadiusProperty, new CornerRadius(21));
            bd.SetValue(Border.BackgroundProperty, new TemplateBindingExtension(BackgroundProperty));
            bd.SetValue(Border.PaddingProperty, new TemplateBindingExtension(PaddingProperty));
            FrameworkElementFactory cp = new FrameworkElementFactory(typeof(ContentPresenter));
            cp.SetValue(HorizontalAlignmentProperty, HorizontalAlignment.Center);
            cp.SetValue(VerticalAlignmentProperty, VerticalAlignment.Center);
            bd.AppendChild(cp);
            tpl.VisualTree = bd;
            b.Template = tpl;
            return b;
        }

        private static Button CreateSecondaryButton(string text, RoutedEventHandler onClick)
        {
            Button b = new Button();
            b.Content = text;
            b.Height = 38;
            b.Padding = new Thickness(18, 0, 18, 0);
            b.Foreground = new SolidColorBrush(TextPrimary);
            b.Background = new SolidColorBrush(Color.FromArgb(26, 255, 255, 255));
            b.FontFamily = new FontFamily("Segoe UI Semibold");
            b.FontSize = 13;
            b.BorderThickness = new Thickness(1);
            b.BorderBrush = new SolidColorBrush(Color.FromArgb(40, 255, 255, 255));
            b.Cursor = Cursors.Hand;
            b.Click += onClick;
            ControlTemplate tpl = new ControlTemplate(typeof(Button));
            FrameworkElementFactory bd = new FrameworkElementFactory(typeof(Border));
            bd.SetValue(Border.CornerRadiusProperty, new CornerRadius(19));
            bd.SetValue(Border.BackgroundProperty, new TemplateBindingExtension(BackgroundProperty));
            bd.SetValue(Border.BorderBrushProperty, new TemplateBindingExtension(BorderBrushProperty));
            bd.SetValue(Border.BorderThicknessProperty, new TemplateBindingExtension(BorderThicknessProperty));
            bd.SetValue(Border.PaddingProperty, new TemplateBindingExtension(PaddingProperty));
            FrameworkElementFactory cp = new FrameworkElementFactory(typeof(ContentPresenter));
            cp.SetValue(HorizontalAlignmentProperty, HorizontalAlignment.Center);
            cp.SetValue(VerticalAlignmentProperty, VerticalAlignment.Center);
            bd.AppendChild(cp);
            tpl.VisualTree = bd;
            b.Template = tpl;
            return b;
        }

        private static CheckBox CreateStyledCheckBox(string label, bool isChecked)
        {
            CheckBox cb = new CheckBox();
            cb.Content = label;
            cb.IsChecked = isChecked;
            cb.Foreground = new SolidColorBrush(TextPrimary);
            cb.FontFamily = new FontFamily("Segoe UI");
            cb.FontSize = 13.5;
            cb.Cursor = Cursors.Hand;
            return cb;
        }

        private static UIElement CreateLogoMark(double size, Color fill)
        {
            Viewbox vb = new Viewbox();
            vb.Width = size;
            vb.Height = size;
            System.Windows.Shapes.Path p = new System.Windows.Shapes.Path();
            p.Fill = new SolidColorBrush(fill);
            p.Data = Geometry.Parse("M51.02,34.94C50.55,35.1 49.68,35.72 49.13,36.39C48.5,37.4 45.87,42.89 44.3,45.82C42.97,47.93 41.44,49.79 39.86,51.02C38.69,51.4 37.7,50.83 37.24,49.51C37.22,47.87 37.36,45.91 37.06,44.78C36.5,44.36 35.7,44.41 34.69,45.25C33.39,47.74 31.68,50.45 30.1,52.06C28.49,53.15 27.72,54.05 27.91,54.8C28.57,55.36 29.68,56.84 30.08,58.78C30.05,60.7 29.94,62.32 30.49,63.51C31.25,63.68 32.01,63.34 33.17,61.8C34.34,59.53 35.7,57.52 37.11,56.54C38.25,56.58 39.23,57.45 39.9,59.06C40.25,61.9 40.07,66.36 39.66,69.94C39.66,71.83 40.33,72.64 41.56,72.84C42.57,72.48 43.58,71.45 44.5,69.94C46.31,66.01 48.17,62.47 49.65,60.1C50.79,58.68 51.85,57.73 53.01,57.3C54.14,57.7 54.95,59.42 55.17,63.32C54.92,67.27 54.58,70.6 54.77,72.11C55.35,72.87 56.25,73.09 57.26,72.82C58.3,71.96 59.19,70.79 60.31,68.52C62.27,64.36 63.79,61.61 65.86,58.68C67.39,57.16 68.61,56.44 69.56,56.37C70.4,56.89 70.85,58.4 70.6,61.71C70.72,62.78 71.17,63.34 72.21,63.45C73.25,62.58 74.86,59.68 76.06,57.74C77.21,56.29 78.55,55.03 80.12,53.67C80.31,53.07 79.95,52.16 78.93,51.26C78.32,50.35 77.91,49.03 77.9,48.37C77.93,45.63 77.79,44.7 77.03,44C76.18,44.08 75.46,44.67 74.92,45.53C73.56,48.31 72.59,49.89 71.26,50.86C70.06,50.8 69.17,49.96 68.5,48.37C68.08,46.34 67.98,42.79 68.29,37.68C68.14,36.07 67.46,35.18 66.72,34.96C65.73,35.07 64.64,35.79 63.58,37.3C61.79,41.18 59.76,45.25 57.48,48.75C56.35,49.83 55.28,50.27 54.33,50.11C53.64,49.3 53.15,47.8 52.87,42.79C53.18,38.55 53.2,36.14 52.44,35.14C51.78,34.9 51.23,34.91 51.02,34.94Z");
            vb.Child = p;
            return vb;
        }
    }
}
