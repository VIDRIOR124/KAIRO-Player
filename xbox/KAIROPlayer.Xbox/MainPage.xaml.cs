using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using KAIROPlayer.Xbox.Models;
using KAIROPlayer.Xbox.Services;
using Windows.Data.Json;
using Windows.Gaming.Input;
using Windows.System;
using Windows.System.Profile;
using Windows.UI;
using Windows.UI.Core;
using Windows.UI.Xaml;
using Windows.UI.Xaml.Controls;
using Windows.UI.Xaml.Input;
using Windows.UI.Xaml.Media;
using Windows.UI.Xaml.Media.Imaging;
using Windows.UI.Xaml.Navigation;
using Windows.UI.Xaml.Shapes;

namespace KAIROPlayer.Xbox
{
    public sealed partial class MainPage : Page
    {
        private static readonly string[] NavOrder = new[]
        {
            "Home", "Songs", "Albums", "Queue", "Connect", "Usb", "NowPlaying"
        };

        private readonly LocalLibraryService _library;
        private readonly LyricsService _lyrics;
        private readonly AudioEngineService _engine;
        private readonly KairoConnectService _connect;
        private readonly Random _vizRng = new Random();

        private readonly List<Rectangle> _spectrumBars = new List<Rectangle>();
        private readonly List<TrackItem> _allTracks = new List<TrackItem>();
        private readonly List<TrackItem> _remoteTracks = new List<TrackItem>();
        private readonly List<TrackItem> _localTracks = new List<TrackItem>();

        private DispatcherTimer _uiTimer;
        private DispatcherTimer _gamepadTimer;

        private string _currentTab = "Home";
        private string _lastNonNowPlayingTab = "Home";
        private string _songsFilterMode = "ALL";
        private AppPlaybackMode _mode = AppPlaybackMode.XboxLocalAndStream;
        private PeerDevice _activePeer;
        private PlaybackSnapshot _remoteSnapshot;
        private bool _remotePollBusy;
        private bool _isUserSeeking;
        private DateTime _lastStickVolUtc = DateTime.MinValue;

        private string _lastArtworkKey = "";
        private string _lastQueueSignature = "";
        private string _lastLyricsSignature = "";
        private int _lastActiveLyricIdx = -1;
        private List<LyricLine> _displayedLyrics = new List<LyricLine>();

        public MainPage()
        {
            this.InitializeComponent();

            _library = new LocalLibraryService();
            _lyrics = new LyricsService();
            _engine = new AudioEngineService(_library, _lyrics);
            _connect = new KairoConnectService(_library, _engine);

            _engine.StateChanged += OnEngineStateChanged;
            _connect.PeersUpdated += OnPeersUpdated;
            _connect.IncomingHandoffRequested += OnIncomingHandoff;

            BuildSpectrumBars();
            ApplyTvOverscanMargins();
            SelectTab("Home", false);
        }

        protected override async void OnNavigatedTo(NavigationEventArgs e)
        {
            base.OnNavigatedTo(e);

            try
            {
                Window.Current.CoreWindow.KeyDown += OnCoreWindowKeyDown;

                _uiTimer = new DispatcherTimer();
                _uiTimer.Interval = TimeSpan.FromMilliseconds(500);
                _uiTimer.Tick += OnUiTimerTick;
                _uiTimer.Start();

                _gamepadTimer = new DispatcherTimer();
                _gamepadTimer.Interval = TimeSpan.FromMilliseconds(70);
                _gamepadTimer.Tick += OnGamepadTimerTick;
                _gamepadTimer.Start();

                UpdateXboxEndpointLabels();
                await _connect.StartAsync();
                await ScanUsbAndRefreshAsync();

                string lastIp = _library.GetLastPeerIp();
                if (!string.IsNullOrEmpty(lastIp))
                {
                    TxtManualIp.Text = lastIp;
                }

                NavHomeBtn.Focus(FocusState.Programmatic);
            }
            catch (Exception ex)
            {
                TxtConnectStatus.Text = "Error de inicio: " + ex.Message;
            }
        }

        protected override void OnNavigatedFrom(NavigationEventArgs e)
        {
            base.OnNavigatedFrom(e);
            Window.Current.CoreWindow.KeyDown -= OnCoreWindowKeyDown;
            if (_uiTimer != null) _uiTimer.Stop();
            if (_gamepadTimer != null) _gamepadTimer.Stop();
            _connect.Stop();
        }

        private void ApplyTvOverscanMargins()
        {
            try
            {
                if (string.Equals(AnalyticsInfo.VersionInfo.DeviceFamily, "Windows.Xbox", StringComparison.OrdinalIgnoreCase))
                {
                    RootGrid.Padding = new Thickness(48, 27, 48, 27);
                }
            }
            catch
            {
                // Keep desktop margins
            }
        }

        private void BuildSpectrumBars()
        {
            SpectrumPanel.Children.Clear();
            _spectrumBars.Clear();
            SolidColorBrush accentBrush = new SolidColorBrush(Color.FromArgb(255, 230, 92, 46));
            SolidColorBrush greenBrush = new SolidColorBrush(Color.FromArgb(255, 56, 201, 118));

            for (int i = 0; i < 20; i++)
            {
                Rectangle r = new Rectangle();
                r.Width = 12;
                r.Height = 6;
                r.RadiusX = 3;
                r.RadiusY = 3;
                r.VerticalAlignment = VerticalAlignment.Bottom;
                r.Fill = (i % 5 == 2) ? greenBrush : accentBrush;
                SpectrumPanel.Children.Add(r);
                _spectrumBars.Add(r);
            }
        }

        private void UpdateXboxEndpointLabels()
        {
            string ip = KairoConnectService.GetLocalIpv4Address();
            string pin = _library.ConnectPin;
            TxtXboxEndpoint.Text = "IP: " + ip + " • PIN: " + pin;
            TxtConnectXboxInfo.Text = "IP: " + ip + " • Puerto: " + KairoConnectService.HttpPort + " • PIN: " + pin;
        }

        private void OnEngineStateChanged()
        {
            var unused = Dispatcher.RunAsync(CoreDispatcherPriority.Normal, () =>
            {
                if (_mode == AppPlaybackMode.XboxLocalAndStream)
                {
                    RenderSnapshot(_engine.GetSnapshot());
                }
            });
        }

        private void OnPeersUpdated()
        {
            var unused = Dispatcher.RunAsync(CoreDispatcherPriority.Normal, RefreshPeersList);
        }

        private void OnIncomingHandoff(TrackItem track)
        {
            var unused = Dispatcher.RunAsync(CoreDispatcherPriority.Normal, () =>
            {
                _mode = AppPlaybackMode.XboxLocalAndStream;
                UpdateModeIndicators();
                RenderSnapshot(_engine.GetSnapshot());
            });
        }

        // ── NAVIGATION ────────────────────────────────────────────────────
        private void OnNavClicked(object sender, RoutedEventArgs e)
        {
            Button btn = sender as Button;
            if (btn != null && btn.Tag is string)
            {
                SelectTab((string)btn.Tag, false);
            }
        }

        private void OnGoConnectClicked(object sender, RoutedEventArgs e)
        {
            SelectTab("Connect", true);
        }

        private void SelectTab(string tabName, bool moveFocusToContent)
        {
            _currentTab = tabName;
            if (tabName != "NowPlaying")
            {
                _lastNonNowPlayingTab = tabName;
            }

            PanelHome.Visibility = (tabName == "Home") ? Visibility.Visible : Visibility.Collapsed;
            PanelSongs.Visibility = (tabName == "Songs") ? Visibility.Visible : Visibility.Collapsed;
            PanelAlbums.Visibility = (tabName == "Albums") ? Visibility.Visible : Visibility.Collapsed;
            PanelQueue.Visibility = (tabName == "Queue") ? Visibility.Visible : Visibility.Collapsed;
            PanelConnect.Visibility = (tabName == "Connect") ? Visibility.Visible : Visibility.Collapsed;
            PanelUsb.Visibility = (tabName == "Usb") ? Visibility.Visible : Visibility.Collapsed;
            PanelNowPlaying.Visibility = (tabName == "NowPlaying") ? Visibility.Visible : Visibility.Collapsed;

            HighlightNavButton(NavHomeBtn, tabName == "Home");
            HighlightNavButton(NavSongsBtn, tabName == "Songs");
            HighlightNavButton(NavAlbumsBtn, tabName == "Albums");
            HighlightNavButton(NavQueueBtn, tabName == "Queue");
            HighlightNavButton(NavConnectBtn, tabName == "Connect");
            HighlightNavButton(NavUsbBtn, tabName == "Usb");
            HighlightNavButton(NavNowPlayingBtn, tabName == "NowPlaying");

            if (moveFocusToContent)
            {
                if (tabName == "Home") BtnHomeShufflePlay.Focus(FocusState.Programmatic);
                else if (tabName == "Songs") SongsListView.Focus(FocusState.Programmatic);
                else if (tabName == "Albums") AlbumsGridView.Focus(FocusState.Programmatic);
                else if (tabName == "Queue") QueueListView.Focus(FocusState.Programmatic);
                else if (tabName == "Connect") BtnScanPeers.Focus(FocusState.Programmatic);
                else if (tabName == "Usb") BtnRescanUsb.Focus(FocusState.Programmatic);
                else if (tabName == "NowPlaying") BtnNpPlayPause.Focus(FocusState.Programmatic);
            }
        }

        private void HighlightNavButton(Button btn, bool active)
        {
            if (active)
            {
                btn.Background = (Brush)Application.Current.Resources["KairoAccentSoft"];
                btn.BorderBrush = (Brush)Application.Current.Resources["KairoAccent"];
                btn.Foreground = (Brush)Application.Current.Resources["KairoText"];
            }
            else
            {
                btn.Background = new SolidColorBrush(Colors.Transparent);
                btn.BorderBrush = new SolidColorBrush(Colors.Transparent);
                btn.Foreground = (Brush)Application.Current.Resources["KairoText2"];
            }
        }

        private Button GetNavButtonForTab(string tabName)
        {
            if (tabName == "Home") return NavHomeBtn;
            if (tabName == "Songs") return NavSongsBtn;
            if (tabName == "Albums") return NavAlbumsBtn;
            if (tabName == "Queue") return NavQueueBtn;
            if (tabName == "Connect") return NavConnectBtn;
            if (tabName == "Usb") return NavUsbBtn;
            if (tabName == "NowPlaying") return NavNowPlayingBtn;
            return NavHomeBtn;
        }

        // ── XBOX CONTROLLER & KEYBOARD INPUT ──────────────────────────────
        private async void OnCoreWindowKeyDown(CoreWindow sender, KeyEventArgs args)
        {
            object focused = FocusManager.GetFocusedElement();
            bool typingInTextBox = focused is TextBox;

            if (args.VirtualKey == VirtualKey.GamepadB || args.VirtualKey == VirtualKey.Escape)
            {
                if (_currentTab == "NowPlaying")
                {
                    SelectTab(_lastNonNowPlayingTab, true);
                    args.Handled = true;
                    return;
                }
                Button navBtn = GetNavButtonForTab(_currentTab);
                if (!ReferenceEquals(focused, navBtn))
                {
                    navBtn.Focus(FocusState.Programmatic);
                    args.Handled = true;
                }
                return;
            }

            if (typingInTextBox) return;

            switch (args.VirtualKey)
            {
                case VirtualKey.GamepadX:
                case VirtualKey.Space:
                    args.Handled = true;
                    await TogglePlayPauseAsync();
                    break;

                case VirtualKey.GamepadY:
                    args.Handled = true;
                    if (_currentTab == "NowPlaying") SelectTab(_lastNonNowPlayingTab, true);
                    else SelectTab("NowPlaying", true);
                    break;

                case VirtualKey.GamepadLeftShoulder:
                    args.Handled = true;
                    StepNavTab(-1);
                    break;

                case VirtualKey.GamepadRightShoulder:
                    args.Handled = true;
                    StepNavTab(1);
                    break;

                case VirtualKey.GamepadLeftTrigger:
                    args.Handled = true;
                    await PreviousTrackAsync();
                    break;

                case VirtualKey.GamepadRightTrigger:
                    args.Handled = true;
                    await NextTrackAsync();
                    break;

                case VirtualKey.GamepadView:
                    args.Handled = true;
                    SelectTab("Connect", true);
                    break;

                case VirtualKey.GamepadMenu:
                    args.Handled = true;
                    SelectTab("Queue", true);
                    break;
            }
        }

        private void StepNavTab(int delta)
        {
            int idx = Array.IndexOf(NavOrder, _currentTab);
            if (idx < 0) idx = 0;
            int nextIdx = (idx + delta + NavOrder.Length) % NavOrder.Length;
            string nextTab = NavOrder[nextIdx];
            SelectTab(nextTab, false);
            GetNavButtonForTab(nextTab).Focus(FocusState.Programmatic);
        }

        private async void OnGamepadTimerTick(object sender, object e)
        {
            PlaybackSnapshot snap = (_mode == AppPlaybackMode.RemoteControl && _remoteSnapshot != null)
                ? _remoteSnapshot
                : _engine.GetSnapshot();

            // Animate spectrum visualizer
            for (int i = 0; i < _spectrumBars.Count; i++)
            {
                double h = snap.IsPlaying ? _vizRng.Next(8, 35) : 5;
                _spectrumBars[i].Height = h;
            }

            // Right thumbstick Y-axis analog volume control
            try
            {
                IReadOnlyList<Gamepad> pads = Gamepad.Gamepads;
                if (pads != null && pads.Count > 0)
                {
                    GamepadReading reading = pads[0].GetCurrentReading();
                    double ry = reading.RightThumbstickY;
                    if (Math.Abs(ry) > 0.38 && (DateTime.UtcNow - _lastStickVolUtc).TotalMilliseconds >= 150)
                    {
                        _lastStickVolUtc = DateTime.UtcNow;
                        int step = ry > 0 ? 4 : -4;
                        await StepVolumeAsync(step);
                    }
                }
            }
            catch
            {
                // Ignore transient gamepad read errors
            }
        }

        private async void OnUiTimerTick(object sender, object e)
        {
            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null)
            {
                if (!_remotePollBusy)
                {
                    _remotePollBusy = true;
                    try
                    {
                        PlaybackSnapshot remote = await _connect.FetchRemoteStateAsync(_activePeer);
                        if (remote != null)
                        {
                            _remoteSnapshot = remote;
                        }
                    }
                    finally
                    {
                        _remotePollBusy = false;
                    }
                }
                if (_remoteSnapshot != null)
                {
                    RenderSnapshot(_remoteSnapshot);
                }
            }
            else
            {
                RenderSnapshot(_engine.GetSnapshot());
            }
        }

        // ── LIBRARY & ALBUMS ──────────────────────────────────────────────
        private async void OnScanUsbClicked(object sender, RoutedEventArgs e)
        {
            await ScanUsbAndRefreshAsync();
        }

        private async Task ScanUsbAndRefreshAsync()
        {
            TxtUsbSummary.Text = "Escaneando dispositivos USB y biblioteca de música...";
            List<TrackItem> found = await _library.ScanAllLocalSourcesAsync();
            _localTracks.Clear();
            _localTracks.AddRange(found);

            if (found.Count == 0)
            {
                TxtUsbSummary.Text = "No se encontraron pistas locales/USB. Conecta una USB (FLAC/WAV/MP3/M4A) o usa KAIRO Connect para reproducir desde tu PC/Android.";
            }
            else
            {
                TxtUsbSummary.Text = found.Count + " pistas locales / USB listas para reproducción en Xbox.";
            }

            RebuildCombinedLibrary();
        }

        private void RebuildCombinedLibrary()
        {
            _allTracks.Clear();
            _allTracks.AddRange(_remoteTracks);
            _allTracks.AddRange(_localTracks);

            int hiResCount = 0;
            for (int i = 0; i < _allTracks.Count; i++)
            {
                if (_allTracks[i].IsHiRes) hiResCount++;
            }

            TxtStatTracks.Text = _allTracks.Count.ToString();
            TxtStatHiRes.Text = hiResCount.ToString();

            UsbListView.ItemsSource = new List<TrackItem>(_localTracks);
            ApplySongsFilter();
            RebuildAlbums();
        }

        private void ApplySongsFilter()
        {
            string query = (TxtSearchSongs.Text ?? "").Trim();
            List<TrackItem> filtered = new List<TrackItem>();

            for (int i = 0; i < _allTracks.Count; i++)
            {
                TrackItem t = _allTracks[i];
                if (_songsFilterMode == "LAN" && t.IsLocal) continue;
                if (_songsFilterMode == "USB" && !t.IsLocal) continue;

                if (!string.IsNullOrEmpty(query))
                {
                    bool hit = (t.Title != null && t.Title.IndexOf(query, StringComparison.OrdinalIgnoreCase) >= 0) ||
                               (t.Artist != null && t.Artist.IndexOf(query, StringComparison.OrdinalIgnoreCase) >= 0) ||
                               (t.Album != null && t.Album.IndexOf(query, StringComparison.OrdinalIgnoreCase) >= 0);
                    if (!hit) continue;
                }
                filtered.Add(t);
            }

            SongsListView.ItemsSource = filtered;
        }

        private void RebuildAlbums()
        {
            Dictionary<string, AlbumGroup> groups = new Dictionary<string, AlbumGroup>(StringComparer.OrdinalIgnoreCase);
            for (int i = 0; i < _allTracks.Count; i++)
            {
                TrackItem t = _allTracks[i];
                string alb = string.IsNullOrWhiteSpace(t.Album) ? "Sin Álbum" : t.Album.Trim();
                string art = string.IsNullOrWhiteSpace(t.Artist) ? "Desconocido" : t.Artist.Trim();
                string key = alb + "|" + art;

                AlbumGroup g;
                if (!groups.TryGetValue(key, out g))
                {
                    g = new AlbumGroup();
                    g.Key = key;
                    g.Title = alb;
                    g.Artist = art;
                    g.ArtworkUrl = t.ArtworkUrl;
                    g.SampleTrack = t;
                    groups[key] = g;
                }
                else if (string.IsNullOrEmpty(g.ArtworkUrl) && !string.IsNullOrEmpty(t.ArtworkUrl))
                {
                    g.ArtworkUrl = t.ArtworkUrl;
                }
                g.Tracks.Add(t);
            }

            List<AlbumGroup> list = new List<AlbumGroup>(groups.Values);
            AlbumsGridView.ItemsSource = list;
            HomeAlbumsGrid.ItemsSource = list;
        }

        private void OnSearchSongsChanged(object sender, TextChangedEventArgs e)
        {
            ApplySongsFilter();
        }

        private void OnFilterSongsClicked(object sender, RoutedEventArgs e)
        {
            Button b = sender as Button;
            if (b != null && b.Tag is string)
            {
                _songsFilterMode = (string)b.Tag;
                BtnFilterAll.Style = (Style)Application.Current.Resources[_songsFilterMode == "ALL" ? "KairoPrimaryButtonStyle" : "KairoActionButtonStyle"];
                BtnFilterLan.Style = (Style)Application.Current.Resources[_songsFilterMode == "LAN" ? "KairoPrimaryButtonStyle" : "KairoActionButtonStyle"];
                BtnFilterUsb.Style = (Style)Application.Current.Resources[_songsFilterMode == "USB" ? "KairoPrimaryButtonStyle" : "KairoActionButtonStyle"];
                ApplySongsFilter();
            }
        }

        private async void OnHomeShufflePlayClicked(object sender, RoutedEventArgs e)
        {
            if (_allTracks.Count == 0)
            {
                SelectTab("Connect", true);
                return;
            }
            Random rng = new Random();
            TrackItem pick = _allTracks[rng.Next(0, _allTracks.Count)];
            await PlayTrackItemAsync(pick, _allTracks);
        }

        private async void OnTrackClicked(object sender, ItemClickEventArgs e)
        {
            TrackItem t = e.ClickedItem as TrackItem;
            if (t == null) return;
            ListView lv = sender as ListView;
            List<TrackItem> ctx = lv != null ? lv.ItemsSource as List<TrackItem> : null;
            await PlayTrackItemAsync(t, ctx ?? _allTracks);
        }

        private async void OnAlbumClicked(object sender, ItemClickEventArgs e)
        {
            AlbumGroup ag = e.ClickedItem as AlbumGroup;
            if (ag == null || ag.Tracks.Count == 0) return;
            await PlayTrackItemAsync(ag.Tracks[0], ag.Tracks);
            SelectTab("NowPlaying", true);
        }

        private async Task PlayTrackItemAsync(TrackItem track, List<TrackItem> contextList)
        {
            if (track == null) return;

            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null && !track.IsLocal)
            {
                JsonObject extra = new JsonObject();
                extra["trackId"] = JsonValue.CreateStringValue(track.Id);
                await _connect.SendRemoteCommandAsync(_activePeer, "playTrack", extra);
            }
            else
            {
                if (_mode == AppPlaybackMode.RemoteControl && track.IsLocal)
                {
                    _mode = AppPlaybackMode.XboxLocalAndStream;
                    UpdateModeIndicators();
                }
                _engine.PlayTrack(track, contextList, 0);
            }
        }

        private async void OnQueueItemClicked(object sender, ItemClickEventArgs e)
        {
            QueueEntry qe = e.ClickedItem as QueueEntry;
            if (qe == null) return;

            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null)
            {
                JsonObject extra = new JsonObject();
                extra["index"] = JsonValue.CreateNumberValue(qe.Index);
                await _connect.SendRemoteCommandAsync(_activePeer, "jumpQueue", extra);
            }
            else
            {
                _engine.JumpToQueueIndex(qe.Index);
            }
        }

        // ── KAIRO CONNECT LAN ─────────────────────────────────────────────
        private void RefreshPeersList()
        {
            List<PeerDevice> peers = _connect.GetPeersSnapshot();
            for (int i = 0; i < peers.Count; i++)
            {
                peers[i].IsConnected = (_activePeer != null && peers[i].DeviceId == _activePeer.DeviceId);
            }
            TxtStatPeers.Text = peers.Count.ToString();
            TxtNoPeersHint.Visibility = peers.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
            PeersListView.ItemsSource = peers;
        }

        private void OnRegenPinClicked(object sender, RoutedEventArgs e)
        {
            _library.RegeneratePin();
            UpdateXboxEndpointLabels();
        }

        private async void OnScanPeersClicked(object sender, RoutedEventArgs e)
        {
            RefreshPeersList();
            string manual = (TxtManualIp.Text ?? "").Trim();
            if (!string.IsNullOrEmpty(manual))
            {
                TxtConnectStatus.Text = "Consultando " + manual + "...";
                ProbeResult pr = await _connect.ProbePeerAsync(manual, KairoConnectService.HttpPort);
                TxtConnectStatus.Text = pr.Reachable ? ("Encontrado: " + pr.Peer.DeviceName) : ("No responde: " + pr.Error);
            }
        }

        private async void OnManualConnectClicked(object sender, RoutedEventArgs e)
        {
            string raw = (TxtManualIp.Text ?? "").Trim();
            if (string.IsNullOrEmpty(raw))
            {
                TxtConnectStatus.Text = "Escribe una IP válida.";
                return;
            }

            string ip = raw;
            int port = KairoConnectService.HttpPort;
            int colon = raw.IndexOf(':');
            if (colon > 0)
            {
                ip = raw.Substring(0, colon).Trim();
                int parsedPort;
                if (int.TryParse(raw.Substring(colon + 1), out parsedPort) && parsedPort > 0) port = parsedPort;
            }

            TxtConnectStatus.Text = "Conectando a " + ip + ":" + port + "...";
            ProbeResult probe = await _connect.ProbePeerAsync(ip, port);
            if (!probe.Reachable || probe.Peer == null)
            {
                TxtConnectStatus.Text = "Error: " + probe.Error;
                return;
            }

            await ConnectToPeerAsync(probe.Peer, AppPlaybackMode.XboxLocalAndStream);
        }

        private async void OnStreamPeerClicked(object sender, RoutedEventArgs e)
        {
            PeerDevice peer = ((FrameworkElement)sender).Tag as PeerDevice;
            if (peer != null)
            {
                await ConnectToPeerAsync(peer, AppPlaybackMode.XboxLocalAndStream);
            }
        }

        private async void OnRemoteControlPeerClicked(object sender, RoutedEventArgs e)
        {
            PeerDevice peer = ((FrameworkElement)sender).Tag as PeerDevice;
            if (peer != null)
            {
                await ConnectToPeerAsync(peer, AppPlaybackMode.RemoteControl);
            }
        }

        private async Task ConnectToPeerAsync(PeerDevice peer, AppPlaybackMode targetMode)
        {
            TxtConnectStatus.Text = "Verificando " + peer.DeviceName + "...";
            ProbeResult probe = await _connect.ProbePeerAsync(peer.Ip, peer.Port);
            if (!probe.Reachable || probe.Peer == null)
            {
                TxtConnectStatus.Text = "No se pudo conectar: " + probe.Error;
                return;
            }

            PeerDevice verified = probe.Peer;
            if (probe.RequiresPairing)
            {
                bool paired = await ShowPinPairingDialogAsync(verified);
                if (!paired)
                {
                    TxtConnectStatus.Text = "Emparejamiento cancelado.";
                    return;
                }
            }

            _activePeer = verified;
            _mode = targetMode;
            _library.SaveLastPeer(verified.Ip, verified.Port, verified.DeviceId, verified.DeviceName);

            TxtConnectStatus.Text = "Cargando biblioteca de " + verified.DeviceName + "...";
            List<TrackItem> remoteLib = await _connect.FetchRemoteLibraryAsync(verified);
            _remoteTracks.Clear();
            _remoteTracks.AddRange(remoteLib);
            RebuildCombinedLibrary();

            if (_mode == AppPlaybackMode.RemoteControl)
            {
                _remoteSnapshot = await _connect.FetchRemoteStateAsync(verified);
                if (_remoteSnapshot != null) RenderSnapshot(_remoteSnapshot);
            }

            UpdateModeIndicators();
            RefreshPeersList();
            TxtConnectStatus.Text = "Conectado a " + verified.DeviceName + " (" + remoteLib.Count + " pistas).";
        }

        private async Task<bool> ShowPinPairingDialogAsync(PeerDevice peer)
        {
            StackPanel panel = new StackPanel();
            panel.Spacing = 10;

            TextBlock desc = new TextBlock();
            desc.Text = "Introduce el PIN de 6 dígitos que aparece en KAIRO Player de " + peer.DeviceName + " (" + peer.Ip + "):";
            desc.TextWrapping = TextWrapping.Wrap;
            panel.Children.Add(desc);

            TextBox pinBox = new TextBox();
            pinBox.PlaceholderText = "Ej. 528541";
            pinBox.MaxLength = 8;
            InputScope scope = new InputScope();
            scope.Names.Add(new InputScopeName(InputScopeNameValue.Number));
            pinBox.InputScope = scope;
            panel.Children.Add(pinBox);

            TextBlock errTxt = new TextBlock();
            errTxt.Foreground = new SolidColorBrush(Color.FromArgb(255, 230, 92, 46));
            errTxt.Visibility = Visibility.Collapsed;
            panel.Children.Add(errTxt);

            while (true)
            {
                ContentDialog dlg = new ContentDialog();
                dlg.Title = "Emparejar con " + peer.DeviceName;
                dlg.Content = panel;
                dlg.PrimaryButtonText = "Emparejar";
                dlg.CloseButtonText = "Cancelar";
                dlg.DefaultButton = ContentDialogButton.Primary;

                ContentDialogResult res = await dlg.ShowAsync();
                if (res != ContentDialogResult.Primary)
                {
                    return false;
                }

                PairResult pair = await _connect.PairPeerAsync(peer.Ip, peer.Port, pinBox.Text);
                if (pair.Success)
                {
                    return true;
                }

                errTxt.Text = string.IsNullOrEmpty(pair.Error) ? "PIN incorrecto, intenta de nuevo." : pair.Error;
                errTxt.Visibility = Visibility.Visible;
            }
        }

        private void OnSwitchModeStreamClicked(object sender, RoutedEventArgs e)
        {
            if (_activePeer == null) return;
            _mode = AppPlaybackMode.XboxLocalAndStream;
            UpdateModeIndicators();
            RenderSnapshot(_engine.GetSnapshot());
        }

        private async void OnSwitchModeRemoteClicked(object sender, RoutedEventArgs e)
        {
            if (_activePeer == null) return;
            _mode = AppPlaybackMode.RemoteControl;
            UpdateModeIndicators();
            _remoteSnapshot = await _connect.FetchRemoteStateAsync(_activePeer);
            if (_remoteSnapshot != null) RenderSnapshot(_remoteSnapshot);
        }

        private void OnDisconnectPeerClicked(object sender, RoutedEventArgs e)
        {
            _activePeer = null;
            _remoteSnapshot = null;
            _mode = AppPlaybackMode.XboxLocalAndStream;
            _remoteTracks.Clear();
            RebuildCombinedLibrary();
            UpdateModeIndicators();
            RefreshPeersList();
            TxtConnectStatus.Text = "Desconectado.";
        }

        private async void OnRemoteEqPresetClicked(object sender, RoutedEventArgs e)
        {
            if (_activePeer == null) return;
            Button btn = sender as Button;
            string tag = btn != null ? btn.Tag as string : "FLAT";
            bool enabled = true;
            double preamp = 0.0;
            double[] gains = new double[10];
            string name = "Flat (Bit-Perfect)";

            if (tag == "FLAT")
            {
                enabled = false;
            }
            else if (tag == "HARMAN")
            {
                name = "Harman Target";
                preamp = -2.5;
                gains = new[] { 3.0, 2.5, 1.0, -0.5, -0.5, 0.5, 1.5, 2.0, 1.5, 1.0 };
            }
            else if (tag == "WARM")
            {
                name = "Warm Hi-Fi";
                preamp = -2.0;
                gains = new[] { 2.5, 2.0, 1.5, 0.5, 0.0, -0.5, -1.0, -1.0, -0.5, 0.0 };
            }
            else if (tag == "BASS")
            {
                name = "Bass Boost";
                preamp = -3.5;
                gains = new[] { 4.5, 4.0, 2.5, 1.0, 0.0, 0.0, 0.5, 1.0, 1.0, 0.5 };
            }
            else if (tag == "VOCAL")
            {
                name = "Vocal Clarity";
                preamp = -2.0;
                gains = new[] { -1.5, -1.0, 0.0, 1.0, 2.5, 3.0, 2.0, 1.0, 0.5, 0.0 };
            }

            bool ok = await _connect.SendRemoteEqAsync(_activePeer, enabled, preamp, gains, name);
            TxtConnectStatus.Text = ok
                ? ("EQ aplicado en " + _activePeer.DeviceName + ": " + name)
                : "No se pudo aplicar EQ remoto.";
        }

        private void UpdateModeIndicators()
        {
            if (_activePeer == null)
            {
                ActivePeerBanner.Visibility = Visibility.Collapsed;
                RemoteEqPanel.Visibility = Visibility.Collapsed;
                TxtRailMode.Text = "Xbox Local / USB";
                TxtRailPeer.Text = "Sin dispositivo LAN activo";
                TxtStatMode.Text = "LOCAL";
                TxtMiniMode.Text = "XBOX LOCAL";
                return;
            }

            ActivePeerBanner.Visibility = Visibility.Visible;
            TxtActivePeerTitle.Text = "Conectado a " + _activePeer.DeviceName + " (" + _activePeer.Platform + ")";
            TxtRailPeer.Text = _activePeer.Ip + ":" + _activePeer.Port;
            RemoteEqPanel.Visibility = (_activePeer.Platform == "WINDOWS" || _activePeer.Platform == "LINUX")
                ? Visibility.Visible
                : Visibility.Collapsed;

            if (_mode == AppPlaybackMode.RemoteControl)
            {
                TxtActivePeerSub.Text = "Modo Control Remoto: el audio suena en " + _activePeer.DeviceName;
                TxtRailMode.Text = "Control Remoto";
                TxtStatMode.Text = "REMOTO";
                TxtMiniMode.Text = "REMOTO: " + _activePeer.DeviceName;
            }
            else
            {
                TxtActivePeerSub.Text = "Modo Stream Xbox: la música de " + _activePeer.DeviceName + " suena en tu Xbox / TV";
                TxtRailMode.Text = "Stream -> Xbox";
                TxtStatMode.Text = "STREAM";
                TxtMiniMode.Text = "STREAM: " + _activePeer.DeviceName;
            }
        }

        // ── TRANSPORT ACTIONS ─────────────────────────────────────────────
        private async void OnPlayPauseClicked(object sender, RoutedEventArgs e)
        {
            await TogglePlayPauseAsync();
        }

        private async void OnPrevClicked(object sender, RoutedEventArgs e)
        {
            await PreviousTrackAsync();
        }

        private async void OnNextClicked(object sender, RoutedEventArgs e)
        {
            await NextTrackAsync();
        }

        private async void OnShuffleClicked(object sender, RoutedEventArgs e)
        {
            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null)
                await _connect.SendRemoteCommandAsync(_activePeer, "cycleShuffle", null);
            else
                _engine.CycleShuffle();
        }

        private async void OnRepeatClicked(object sender, RoutedEventArgs e)
        {
            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null)
                await _connect.SendRemoteCommandAsync(_activePeer, "cycleRepeat", null);
            else
                _engine.CycleRepeat();
        }

        private async void OnMuteClicked(object sender, RoutedEventArgs e)
        {
            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null)
                await _connect.SendRemoteCommandAsync(_activePeer, "toggleMute", null);
            else
                _engine.ToggleMute();
        }

        private async void OnVolDownClicked(object sender, RoutedEventArgs e)
        {
            await StepVolumeAsync(-5);
        }

        private async void OnVolUpClicked(object sender, RoutedEventArgs e)
        {
            await StepVolumeAsync(5);
        }

        private async void OnSeekSliderChanged(object sender, PointerRoutedEventArgs e)
        {
            await ApplySliderSeekAsync();
        }

        private async void OnSeekSliderKeyUp(object sender, KeyRoutedEventArgs e)
        {
            if (e.Key == VirtualKey.GamepadDPadLeft || e.Key == VirtualKey.GamepadDPadRight ||
                e.Key == VirtualKey.Left || e.Key == VirtualKey.Right || e.Key == VirtualKey.Enter || e.Key == VirtualKey.GamepadA)
            {
                await ApplySliderSeekAsync();
            }
        }

        private async Task ApplySliderSeekAsync()
        {
            PlaybackSnapshot snap = (_mode == AppPlaybackMode.RemoteControl && _remoteSnapshot != null)
                ? _remoteSnapshot
                : _engine.GetSnapshot();
            if (snap.DurationMs <= 0) return;

            long targetMs = (long)(NpSeekSlider.Value / 100.0 * snap.DurationMs);
            _isUserSeeking = false;

            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null)
            {
                JsonObject extra = new JsonObject();
                extra["positionMs"] = JsonValue.CreateNumberValue(targetMs);
                await _connect.SendRemoteCommandAsync(_activePeer, "seek", extra);
            }
            else
            {
                _engine.SeekMilliseconds(targetMs);
            }
        }

        private async Task TogglePlayPauseAsync()
        {
            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null)
            {
                await _connect.SendRemoteCommandAsync(_activePeer, "toggle", null);
            }
            else
            {
                PlaybackSnapshot snap = _engine.GetSnapshot();
                if (!snap.IsActive && snap.Queue.Count == 0 && _allTracks.Count > 0)
                {
                    await PlayTrackItemAsync(_allTracks[0], _allTracks);
                }
                else
                {
                    _engine.TogglePlayPause();
                }
            }
        }

        private async Task NextTrackAsync()
        {
            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null)
                await _connect.SendRemoteCommandAsync(_activePeer, "next", null);
            else
                _engine.Next();
        }

        private async Task PreviousTrackAsync()
        {
            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null)
                await _connect.SendRemoteCommandAsync(_activePeer, "prev", null);
            else
                _engine.Previous();
        }

        private async Task StepVolumeAsync(int delta)
        {
            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null)
            {
                JsonObject extra = new JsonObject();
                extra["delta"] = JsonValue.CreateNumberValue(delta);
                await _connect.SendRemoteCommandAsync(_activePeer, "stepVolume", extra);
            }
            else
            {
                _engine.StepVolume(delta);
            }
        }

        // ── RENDER SNAPSHOT TO XAML ───────────────────────────────────────
        private async void RenderSnapshot(PlaybackSnapshot snap)
        {
            if (snap == null) return;

            TxtSrcBadge.Text = string.IsNullOrEmpty(snap.SourceBadge) ? "IDLE" : snap.SourceBadge;
            TxtDspBadge.Text = string.IsNullOrEmpty(snap.DspBadge) ? "DIRECT" : snap.DspBadge;
            TxtOutBadge.Text = string.IsNullOrEmpty(snap.OutBadge) ? "XBOX" : snap.OutBadge;
            TxtDacBadge.Text = string.IsNullOrEmpty(snap.DacName) ? "Xbox Console Audio" : snap.DacName;

            if (snap.IsPlaying)
            {
                TxtStatusBadge.Text = "PLAYING";
                TxtStatusBadge.Foreground = (Brush)Application.Current.Resources["KairoGreen"];
            }
            else if (snap.IsActive)
            {
                TxtStatusBadge.Text = "PAUSED";
                TxtStatusBadge.Foreground = (Brush)Application.Current.Resources["KairoGold"];
            }
            else
            {
                TxtStatusBadge.Text = "STANDBY";
                TxtStatusBadge.Foreground = (Brush)Application.Current.Resources["KairoText2"];
            }

            string title = string.IsNullOrEmpty(snap.Title) ? "Not Playing" : snap.Title;
            string artistLine = string.IsNullOrEmpty(snap.Artist)
                ? snap.TransportLabel
                : (string.IsNullOrEmpty(snap.Album) ? snap.Artist : (snap.Artist + " — " + snap.Album));

            TxtMiniTitle.Text = title;
            TxtMiniArtist.Text = artistLine;
            TxtNpTitle.Text = title;
            TxtNpArtist.Text = artistLine;
            TxtNpQuality.Text = string.IsNullOrEmpty(snap.QualityLabel) ? snap.TransportLabel : (snap.QualityLabel + " • " + snap.TransportLabel);

            string playIcon = snap.IsPlaying ? "⏸" : "▶";
            BtnMiniPlayPause.Content = playIcon;
            BtnNpPlayPause.Content = playIcon;

            BtnNpShuffle.Content = "SHF: " + snap.ShuffleMode;
            BtnQueueShuffle.Content = "Shuffle: " + snap.ShuffleMode;
            BtnNpRepeat.Content = "RPT: " + snap.RepeatMode;
            BtnQueueRepeat.Content = "Repeat: " + snap.RepeatMode;

            string volText = snap.Muted ? "MUTE" : (snap.VolumePercent + "%");
            TxtMiniVolume.Text = "VOL " + volText;
            TxtNpVolume.Text = volText;
            BtnNpMute.Content = snap.Muted ? "🔇" : "🔊";

            double pct = (snap.DurationMs > 0)
                ? Math.Min(100.0, Math.Max(0.0, (snap.PositionMs * 100.0) / snap.DurationMs))
                : 0.0;
            MiniProgressBar.Value = pct;
            if (!_isUserSeeking && !ReferenceEquals(FocusManager.GetFocusedElement(), NpSeekSlider))
            {
                NpSeekSlider.Value = pct;
            }

            string timeStr = TrackItem.FormatMs(snap.PositionMs) + " / " + TrackItem.FormatMs(snap.DurationMs);
            TxtMiniTime.Text = timeStr;
            TxtNpElapsed.Text = TrackItem.FormatMs(snap.PositionMs);
            TxtNpTotal.Text = TrackItem.FormatMs(snap.DurationMs);

            // Queue incremental update
            string qSig = snap.TrackId + "|" + snap.Queue.Count + "|" + (snap.Queue.Count > 0 ? snap.Queue[0].TrackId : "");
            if (qSig != _lastQueueSignature)
            {
                _lastQueueSignature = qSig;
                QueueListView.ItemsSource = snap.Queue;
            }

            // Artwork update (cached by key)
            string artKey = snap.TrackId + "|" + snap.ArtworkUrl;
            if (artKey != _lastArtworkKey)
            {
                _lastArtworkKey = artKey;
                await UpdateArtworkImagesAsync(snap);
            }

            // Lyrics update & active line sync
            string lyrSig = snap.TrackId + "|" + snap.Lyrics.Count;
            if (lyrSig != _lastLyricsSignature)
            {
                _lastLyricsSignature = lyrSig;
                _lastActiveLyricIdx = -1;
                _displayedLyrics = new List<LyricLine>(snap.Lyrics);
                LyricsListView.ItemsSource = _displayedLyrics;
                TxtLyricsEmpty.Visibility = _displayedLyrics.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
                TxtLyricsHeader.Text = snap.LyricsSynced
                    ? "LETRAS SINCRONIZADAS (LRCLIB)"
                    : (_displayedLyrics.Count > 0 ? "LETRA DE LA CANCIÓN (LRCLIB)" : "LETRAS SINCRONIZADAS (LRCLIB)");
            }

            if (snap.LyricsSynced && _displayedLyrics.Count > 0)
            {
                int activeIdx = -1;
                for (int i = 0; i < _displayedLyrics.Count; i++)
                {
                    if (_displayedLyrics[i].TimeMs <= snap.PositionMs + 250)
                    {
                        activeIdx = i;
                    }
                    else
                    {
                        break;
                    }
                }

                if (activeIdx != _lastActiveLyricIdx)
                {
                    _lastActiveLyricIdx = activeIdx;
                    for (int i = 0; i < _displayedLyrics.Count; i++)
                    {
                        _displayedLyrics[i].IsActive = (i == activeIdx);
                    }
                    if (activeIdx >= 0 && activeIdx < _displayedLyrics.Count)
                    {
                        try { LyricsListView.ScrollIntoView(_displayedLyrics[activeIdx], ScrollIntoViewAlignment.Leading); }
                        catch { }
                    }
                }
            }
        }

        private async Task UpdateArtworkImagesAsync(PlaybackSnapshot snap)
        {
            if (!string.IsNullOrEmpty(snap.ArtworkUrl))
            {
                try
                {
                    BitmapImage bmp = new BitmapImage(new Uri(snap.ArtworkUrl));
                    NpArtworkImg.Source = bmp;
                    MiniArtworkImg.Source = bmp;
                    return;
                }
                catch { }
            }

            TrackItem local = _library.FindLocalTrackById(snap.TrackId);
            if (local != null && local.LocalFile != null)
            {
                BitmapImage thumb = await _library.GetLocalTrackArtworkAsync(local.LocalFile);
                NpArtworkImg.Source = thumb;
                MiniArtworkImg.Source = thumb;
                return;
            }

            NpArtworkImg.Source = null;
            MiniArtworkImg.Source = null;
        }
    }
}
