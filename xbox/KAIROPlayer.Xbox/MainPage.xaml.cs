using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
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
            "Search", "Home", "Recent", "Artists", "Albums", "Songs", "Genres", "Usb", "HiRes", "Favorites", "Playlists", "Connect", "DacEq"
        };

        private static readonly string[] EqFreqLabels = new[]
        {
            "31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz", "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz"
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
        private readonly List<EqBandItem> _eqBands = new List<EqBandItem>();
        private readonly ObservableCollection<PeerDevice> _peersCollection = new ObservableCollection<PeerDevice>();

        private DispatcherTimer _uiTimer;
        private DispatcherTimer _gamepadTimer;

        private string _currentTab = "Home";
        private string _songsFilterMode = "ALL";
        private string _drillSourceTab = "";
        private BrowseCardItem _activeDrillCard;
        private List<TrackItem> _drillTracks = new List<TrackItem>();

        private AppPlaybackMode _mode = AppPlaybackMode.XboxLocalAndStream;
        private PeerDevice _activePeer;
        private PlaybackSnapshot _remoteSnapshot;
        private bool _remotePollBusy;
        private bool _isUserSeeking;
        private bool _isDialogOpen;
        private bool _rightShowQueue;
        private string _npMode = "LYRICS";
        private long _lyricOffsetMs;
        private bool _eqEnabled;
        private double _eqPreampDb;
        private string _eqPresetName = "Flat (Bit-Perfect)";
        private DateTime _lastStickVolUtc = DateTime.MinValue;

        private string _lastTrackId = "";
        private string _lastArtworkKey = "";
        private string _lastQueueSignature = "";
        private string _lastLyricsSignature = "";
        private int _lastActiveLyricIdx = -1;
        private List<LyricLine> _displayedLyrics = new List<LyricLine>();
        private List<LyricLine> _manualOverrideLyrics;
        private string _manualOverrideTrackId = "";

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
            BuildEqBands();
            PeersItemsControl.ItemsSource = _peersCollection;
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
                    RootGrid.Padding = new Thickness(34, 18, 34, 14);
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
                r.Width = 10;
                r.Height = 4;
                r.RadiusX = 3;
                r.RadiusY = 3;
                r.VerticalAlignment = VerticalAlignment.Bottom;
                r.Fill = (i % 5 == 2) ? greenBrush : accentBrush;
                SpectrumPanel.Children.Add(r);
                _spectrumBars.Add(r);
            }
        }

        private void BuildEqBands()
        {
            _eqBands.Clear();
            for (int i = 0; i < EqFreqLabels.Length; i++)
            {
                EqBandItem b = new EqBandItem();
                b.Index = i;
                b.FreqLabel = EqFreqLabels[i];
                b.GainDb = 0.0;
                _eqBands.Add(b);
            }
            EqBandsItemsControl.ItemsSource = new List<EqBandItem>(_eqBands);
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

        // ── NAVIGATION & VIEWS ────────────────────────────────────────────
        private void OnNavClicked(object sender, RoutedEventArgs e)
        {
            Button btn = sender as Button;
            if (btn != null && btn.Tag is string)
            {
                _drillSourceTab = "";
                _activeDrillCard = null;
                SelectTab((string)btn.Tag, false);
            }
        }

        private void OnSignalPathClicked(object sender, RoutedEventArgs e)
        {
            _drillSourceTab = "";
            _activeDrillCard = null;
            OverlayNowPlaying.Visibility = Visibility.Collapsed;
            SelectTab("DacEq", true);
        }

        private void OnGoConnectClicked(object sender, RoutedEventArgs e)
        {
            _drillSourceTab = "";
            _activeDrillCard = null;
            OverlayNowPlaying.Visibility = Visibility.Collapsed;
            SelectTab("Connect", true);
        }

        private void SelectTab(string tabName, bool moveFocusToContent)
        {
            _currentTab = tabName;

            bool showSongsPanel = (tabName == "Songs" || tabName == "Recent" || tabName == "HiRes" || tabName == "Favorites" || tabName == "Drill");
            bool showCardsPanel = (tabName == "Albums" || tabName == "Artists" || tabName == "Genres" || tabName == "Playlists");

            PanelHome.Visibility = (tabName == "Home") ? Visibility.Visible : Visibility.Collapsed;
            PanelSearch.Visibility = (tabName == "Search") ? Visibility.Visible : Visibility.Collapsed;
            PanelSongs.Visibility = showSongsPanel ? Visibility.Visible : Visibility.Collapsed;
            PanelCardsGrid.Visibility = showCardsPanel ? Visibility.Visible : Visibility.Collapsed;
            PanelConnect.Visibility = (tabName == "Connect") ? Visibility.Visible : Visibility.Collapsed;
            PanelUsb.Visibility = (tabName == "Usb") ? Visibility.Visible : Visibility.Collapsed;
            PanelDacEq.Visibility = (tabName == "DacEq") ? Visibility.Visible : Visibility.Collapsed;

            HighlightNavButton(NavSearchBtn, tabName == "Search");
            HighlightNavButton(NavHomeBtn, tabName == "Home");
            HighlightNavButton(NavRecentBtn, tabName == "Recent");
            HighlightNavButton(NavArtistsBtn, tabName == "Artists");
            HighlightNavButton(NavAlbumsBtn, tabName == "Albums" || (_drillSourceTab == "Albums" && tabName == "Drill"));
            HighlightNavButton(NavSongsBtn, tabName == "Songs");
            HighlightNavButton(NavGenresBtn, tabName == "Genres" || (_drillSourceTab == "Genres" && tabName == "Drill"));
            HighlightNavButton(NavUsbBtn, tabName == "Usb");
            HighlightNavButton(NavHiResBtn, tabName == "HiRes");
            HighlightNavButton(NavFavoritesBtn, tabName == "Favorites");
            HighlightNavButton(NavPlaylistsBtn, tabName == "Playlists" || (_drillSourceTab == "Playlists" && tabName == "Drill"));
            HighlightNavButton(NavConnectBtn, tabName == "Connect");
            HighlightNavButton(NavDacEqBtn, tabName == "DacEq");

            if (showSongsPanel) ConfigureSongsPanelForTab(tabName);
            else if (showCardsPanel) PopulateCardsGridForTab(tabName);

            if (moveFocusToContent)
            {
                if (tabName == "Home") BtnHomeShufflePlay.Focus(FocusState.Programmatic);
                else if (tabName == "Search") TxtGlobalSearch.Focus(FocusState.Programmatic);
                else if (showSongsPanel) SongsListView.Focus(FocusState.Programmatic);
                else if (showCardsPanel) CardsGridView.Focus(FocusState.Programmatic);
                else if (tabName == "Connect") BtnScanPeers.Focus(FocusState.Programmatic);
                else if (tabName == "Usb") BtnRescanUsb.Focus(FocusState.Programmatic);
                else if (tabName == "DacEq") BtnDacMute.Focus(FocusState.Programmatic);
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
            if (tabName == "Search") return NavSearchBtn;
            if (tabName == "Home") return NavHomeBtn;
            if (tabName == "Recent") return NavRecentBtn;
            if (tabName == "Artists") return NavArtistsBtn;
            if (tabName == "Albums") return NavAlbumsBtn;
            if (tabName == "Songs") return NavSongsBtn;
            if (tabName == "Genres") return NavGenresBtn;
            if (tabName == "Usb") return NavUsbBtn;
            if (tabName == "HiRes") return NavHiResBtn;
            if (tabName == "Favorites") return NavFavoritesBtn;
            if (tabName == "Playlists") return NavPlaylistsBtn;
            if (tabName == "Connect") return NavConnectBtn;
            if (tabName == "DacEq") return NavDacEqBtn;
            return NavHomeBtn;
        }

        // ── XBOX GAMEPAD & KEYBOARD SHORTCUTS ─────────────────────────────
        private async void OnCoreWindowKeyDown(CoreWindow sender, KeyEventArgs args)
        {
            if (_isDialogOpen) return;

            object focused = FocusManager.GetFocusedElement();
            if (focused is TextBox) return;

            if (args.VirtualKey == VirtualKey.GamepadB || args.VirtualKey == VirtualKey.Escape)
            {
                if (OverlayNowPlaying.Visibility == Visibility.Visible)
                {
                    CloseNowPlayingOverlay();
                    args.Handled = true;
                    return;
                }
                if (_currentTab == "Drill" && !string.IsNullOrEmpty(_drillSourceTab))
                {
                    string backTab = _drillSourceTab;
                    _drillSourceTab = "";
                    _activeDrillCard = null;
                    SelectTab(backTab, true);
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

            switch (args.VirtualKey)
            {
                case VirtualKey.GamepadX:
                case VirtualKey.Space:
                    args.Handled = true;
                    await TogglePlayPauseAsync();
                    break;

                case VirtualKey.GamepadY:
                    args.Handled = true;
                    if (OverlayNowPlaying.Visibility == Visibility.Visible) CloseNowPlayingOverlay();
                    else OpenNowPlayingOverlay();
                    break;

                case VirtualKey.GamepadLeftShoulder:
                    args.Handled = true;
                    if (OverlayNowPlaying.Visibility == Visibility.Visible) CloseNowPlayingOverlay();
                    StepNavTab(-1);
                    break;

                case VirtualKey.GamepadRightShoulder:
                    args.Handled = true;
                    if (OverlayNowPlaying.Visibility == Visibility.Visible) CloseNowPlayingOverlay();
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
                    OverlayNowPlaying.Visibility = Visibility.Collapsed;
                    _drillSourceTab = "";
                    SelectTab("Connect", true);
                    break;

                case VirtualKey.GamepadMenu:
                    args.Handled = true;
                    OverlayNowPlaying.Visibility = Visibility.Collapsed;
                    _drillSourceTab = "";
                    SelectTab("DacEq", true);
                    break;
            }
        }

        private void StepNavTab(int delta)
        {
            string baseTab = _currentTab == "Drill" && !string.IsNullOrEmpty(_drillSourceTab) ? _drillSourceTab : _currentTab;
            int idx = Array.IndexOf(NavOrder, baseTab);
            if (idx < 0) idx = 1;
            int nextIdx = (idx + delta + NavOrder.Length) % NavOrder.Length;
            string nextTab = NavOrder[nextIdx];
            _drillSourceTab = "";
            _activeDrillCard = null;
            SelectTab(nextTab, false);
            GetNavButtonForTab(nextTab).Focus(FocusState.Programmatic);
        }

        private async void OnGamepadTimerTick(object sender, object e)
        {
            PlaybackSnapshot snap = (_mode == AppPlaybackMode.RemoteControl && _remoteSnapshot != null)
                ? _remoteSnapshot
                : _engine.GetSnapshot();

            for (int i = 0; i < _spectrumBars.Count; i++)
            {
                _spectrumBars[i].Height = snap.IsPlaying ? _vizRng.Next(6, 28) : 4;
            }

            if (_isDialogOpen) return;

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

        // ── LIBRARY, ALBUMS, ARTISTS, GENRES, FAVORITES & PLAYLISTS ──────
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
                TxtUsbSummary.Text = "No hay pistas locales/USB. Conecta una USB (FLAC/WAV/MP3/M4A) o usa Dispositivos LAN.";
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
            TxtStatFavs.Text = _library.LoadFavorites().Count.ToString();

            UsbListView.ItemsSource = new List<TrackItem>(_localTracks);
            RebuildHomeShelves();

            if (_currentTab == "Search") ApplyGlobalSearch();
            else if (_currentTab == "Songs" || _currentTab == "Recent" || _currentTab == "HiRes" || _currentTab == "Favorites")
                ConfigureSongsPanelForTab(_currentTab);
            else if (_currentTab == "Albums" || _currentTab == "Artists" || _currentTab == "Genres" || _currentTab == "Playlists")
                PopulateCardsGridForTab(_currentTab);
        }

        private List<BrowseCardItem> BuildAlbumCards(bool hiResOnly)
        {
            Dictionary<string, BrowseCardItem> map = new Dictionary<string, BrowseCardItem>(StringComparer.OrdinalIgnoreCase);
            for (int i = 0; i < _allTracks.Count; i++)
            {
                TrackItem t = _allTracks[i];
                if (hiResOnly && !t.IsHiRes) continue;
                string alb = string.IsNullOrWhiteSpace(t.Album) ? "Sin Álbum" : t.Album.Trim();
                string art = string.IsNullOrWhiteSpace(t.Artist) ? "Desconocido" : t.Artist.Trim();
                string key = alb + "|" + art;

                BrowseCardItem card;
                if (!map.TryGetValue(key, out card))
                {
                    card = new BrowseCardItem();
                    card.Kind = "ALBUM";
                    card.Key = key;
                    card.Title = alb;
                    card.Subtitle = art;
                    card.ArtworkUrl = t.ArtworkUrl;
                    card.TierLabel = t.IsHiRes ? "HR" : "SQ";
                    map[key] = card;
                }
                else
                {
                    if (string.IsNullOrEmpty(card.ArtworkUrl) && !string.IsNullOrEmpty(t.ArtworkUrl)) card.ArtworkUrl = t.ArtworkUrl;
                    if (t.IsHiRes) card.TierLabel = "HR";
                }
                card.Tracks.Add(t);
            }

            List<BrowseCardItem> list = new List<BrowseCardItem>(map.Values);
            for (int i = 0; i < list.Count; i++)
            {
                int c = list[i].Tracks.Count;
                list[i].CountLabel = c == 1 ? "1 pista" : (c + " pistas");
            }
            return list;
        }

        private void RebuildHomeShelves()
        {
            List<BrowseCardItem> allAlbums = BuildAlbumCards(false);
            List<BrowseCardItem> recentTop = new List<BrowseCardItem>();
            for (int i = 0; i < allAlbums.Count && i < 12; i++) recentTop.Add(allAlbums[i]);

            HomeAlbumsItems.ItemsSource = recentTop;
            TxtHomeEmptyHint.Visibility = recentTop.Count == 0 ? Visibility.Visible : Visibility.Collapsed;

            List<BrowseCardItem> hrAlbums = BuildAlbumCards(true);
            List<BrowseCardItem> hrTop = new List<BrowseCardItem>();
            for (int i = 0; i < hrAlbums.Count && i < 12; i++) hrTop.Add(hrAlbums[i]);

            HomeHiResItems.ItemsSource = hrTop;
            Visibility hrVis = hrTop.Count > 0 ? Visibility.Visible : Visibility.Collapsed;
            TxtHomeHiResHeader.Visibility = hrVis;
            HomeHiResItems.Visibility = hrVis;
        }

        private void PopulateCardsGridForTab(string tabName)
        {
            List<BrowseCardItem> cards = new List<BrowseCardItem>();
            if (tabName == "Albums")
            {
                TxtCardsGridTitle.Text = "Álbumes";
                cards = BuildAlbumCards(false);
            }
            else if (tabName == "Artists")
            {
                TxtCardsGridTitle.Text = "Artistas";
                Dictionary<string, BrowseCardItem> map = new Dictionary<string, BrowseCardItem>(StringComparer.OrdinalIgnoreCase);
                for (int i = 0; i < _allTracks.Count; i++)
                {
                    TrackItem t = _allTracks[i];
                    string art = string.IsNullOrWhiteSpace(t.Artist) ? "Desconocido" : t.Artist.Trim();
                    BrowseCardItem card;
                    if (!map.TryGetValue(art, out card))
                    {
                        card = new BrowseCardItem();
                        card.Kind = "ARTIST";
                        card.Key = art;
                        card.Title = art;
                        card.Subtitle = "Artista";
                        card.ArtworkUrl = t.ArtworkUrl;
                        card.TierLabel = t.IsHiRes ? "HR" : "SQ";
                        map[art] = card;
                    }
                    else
                    {
                        if (string.IsNullOrEmpty(card.ArtworkUrl) && !string.IsNullOrEmpty(t.ArtworkUrl)) card.ArtworkUrl = t.ArtworkUrl;
                        if (t.IsHiRes) card.TierLabel = "HR";
                    }
                    card.Tracks.Add(t);
                }
                cards = new List<BrowseCardItem>(map.Values);
            }
            else if (tabName == "Genres")
            {
                TxtCardsGridTitle.Text = "Géneros";
                Dictionary<string, BrowseCardItem> map = new Dictionary<string, BrowseCardItem>(StringComparer.OrdinalIgnoreCase);
                for (int i = 0; i < _allTracks.Count; i++)
                {
                    TrackItem t = _allTracks[i];
                    string g = string.IsNullOrWhiteSpace(t.Genre) ? "Sin Género" : t.Genre.Trim();
                    BrowseCardItem card;
                    if (!map.TryGetValue(g, out card))
                    {
                        card = new BrowseCardItem();
                        card.Kind = "GENRE";
                        card.Key = g;
                        card.Title = g;
                        card.Subtitle = "Género";
                        card.ArtworkUrl = t.ArtworkUrl;
                        card.TierLabel = t.IsHiRes ? "HR" : "SQ";
                        map[g] = card;
                    }
                    else
                    {
                        if (string.IsNullOrEmpty(card.ArtworkUrl) && !string.IsNullOrEmpty(t.ArtworkUrl)) card.ArtworkUrl = t.ArtworkUrl;
                        if (t.IsHiRes) card.TierLabel = "HR";
                    }
                    card.Tracks.Add(t);
                }
                cards = new List<BrowseCardItem>(map.Values);
            }
            else if (tabName == "Playlists")
            {
                TxtCardsGridTitle.Text = "Playlists";
                List<PlaylistEntry> pls = _library.LoadPlaylists();
                Dictionary<string, TrackItem> byId = new Dictionary<string, TrackItem>();
                for (int i = 0; i < _allTracks.Count; i++) byId[_allTracks[i].Id] = _allTracks[i];

                for (int i = 0; i < pls.Count; i++)
                {
                    PlaylistEntry pl = pls[i];
                    BrowseCardItem card = new BrowseCardItem();
                    card.Kind = "PLAYLIST";
                    card.Key = pl.Id;
                    card.Title = pl.Name;
                    card.Subtitle = "Playlist";
                    card.TierLabel = "PL";
                    for (int j = 0; j < pl.TrackIds.Count; j++)
                    {
                        TrackItem tr;
                        if (byId.TryGetValue(pl.TrackIds[j], out tr))
                        {
                            card.Tracks.Add(tr);
                            if (string.IsNullOrEmpty(card.ArtworkUrl) && !string.IsNullOrEmpty(tr.ArtworkUrl)) card.ArtworkUrl = tr.ArtworkUrl;
                        }
                    }
                    cards.Add(card);
                }
            }

            for (int i = 0; i < cards.Count; i++)
            {
                int c = cards[i].Tracks.Count;
                cards[i].CountLabel = c == 1 ? "1 pista" : (c + " pistas");
            }

            CardsGridView.ItemsSource = cards;
            TxtCardsGridEmpty.Visibility = cards.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        }

        private void ConfigureSongsPanelForTab(string tabName)
        {
            if (tabName == "Drill" && _activeDrillCard != null)
            {
                BtnDrillBack.Visibility = Visibility.Visible;
                DrillHeroCard.Visibility = Visibility.Visible;
                SongsFilterBar.Visibility = Visibility.Collapsed;
                TxtSongsHeader.Text = _activeDrillCard.Subtitle;
                TxtDrillTitle.Text = _activeDrillCard.Title;
                TxtDrillSub.Text = _activeDrillCard.Subtitle + " • " + _activeDrillCard.CountLabel;
                DrillHeroArt.Source = _activeDrillCard.ArtworkImage;
                SongsListView.ItemsSource = new List<TrackItem>(_drillTracks);
                return;
            }

            BtnDrillBack.Visibility = Visibility.Collapsed;
            DrillHeroCard.Visibility = Visibility.Collapsed;

            if (tabName == "Recent")
            {
                TxtSongsHeader.Text = "Agregados recientemente";
                SongsFilterBar.Visibility = Visibility.Collapsed;
                List<TrackItem> rev = new List<TrackItem>();
                for (int i = _allTracks.Count - 1; i >= 0 && rev.Count < 100; i--) rev.Add(_allTracks[i]);
                SongsListView.ItemsSource = rev;
            }
            else if (tabName == "HiRes")
            {
                TxtSongsHeader.Text = "DSD / Hi-Res Masters";
                SongsFilterBar.Visibility = Visibility.Collapsed;
                List<TrackItem> hr = new List<TrackItem>();
                for (int i = 0; i < _allTracks.Count; i++)
                {
                    if (_allTracks[i].IsHiRes) hr.Add(_allTracks[i]);
                }
                SongsListView.ItemsSource = hr;
            }
            else if (tabName == "Favorites")
            {
                TxtSongsHeader.Text = "Favoritos";
                SongsFilterBar.Visibility = Visibility.Collapsed;
                HashSet<string> favs = _library.LoadFavorites();
                List<TrackItem> favList = new List<TrackItem>();
                for (int i = 0; i < _allTracks.Count; i++)
                {
                    if (favs.Contains(_allTracks[i].Id)) favList.Add(_allTracks[i]);
                }
                SongsListView.ItemsSource = favList;
            }
            else
            {
                TxtSongsHeader.Text = "Canciones";
                SongsFilterBar.Visibility = Visibility.Visible;
                ApplySongsFilter();
            }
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

        private void ApplyGlobalSearch()
        {
            string query = (TxtGlobalSearch.Text ?? "").Trim();
            List<TrackItem> filtered = new List<TrackItem>();

            for (int i = 0; i < _allTracks.Count; i++)
            {
                TrackItem t = _allTracks[i];
                if (string.IsNullOrEmpty(query))
                {
                    filtered.Add(t);
                    if (filtered.Count >= 120) break;
                }
                else
                {
                    bool hit = (t.Title != null && t.Title.IndexOf(query, StringComparison.OrdinalIgnoreCase) >= 0) ||
                               (t.Artist != null && t.Artist.IndexOf(query, StringComparison.OrdinalIgnoreCase) >= 0) ||
                               (t.Album != null && t.Album.IndexOf(query, StringComparison.OrdinalIgnoreCase) >= 0) ||
                               (t.QualityBadge != null && t.QualityBadge.IndexOf(query, StringComparison.OrdinalIgnoreCase) >= 0);
                    if (hit) filtered.Add(t);
                }
            }
            SearchListView.ItemsSource = filtered;
        }

        private void OnGlobalSearchChanged(object sender, TextChangedEventArgs e)
        {
            ApplyGlobalSearch();
        }

        private void OnClearGlobalSearchClicked(object sender, RoutedEventArgs e)
        {
            TxtGlobalSearch.Text = "";
            ApplyGlobalSearch();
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

        private void OnCardButtonClicked(object sender, RoutedEventArgs e)
        {
            BrowseCardItem card = ((FrameworkElement)sender).Tag as BrowseCardItem;
            if (card != null)
            {
                OpenDrilldown(card, "Home");
            }
        }

        private void OnCardsGridItemClicked(object sender, ItemClickEventArgs e)
        {
            BrowseCardItem card = e.ClickedItem as BrowseCardItem;
            if (card != null)
            {
                OpenDrilldown(card, _currentTab);
            }
        }

        private void OpenDrilldown(BrowseCardItem card, string fromTab)
        {
            _drillSourceTab = fromTab;
            _activeDrillCard = card;
            _drillTracks = new List<TrackItem>(card.Tracks);
            SelectTab("Drill", true);
        }

        private void OnDrillBackClicked(object sender, RoutedEventArgs e)
        {
            string backTab = string.IsNullOrEmpty(_drillSourceTab) ? "Albums" : _drillSourceTab;
            _drillSourceTab = "";
            _activeDrillCard = null;
            SelectTab(backTab, true);
        }

        private async void OnDrillPlayAllClicked(object sender, RoutedEventArgs e)
        {
            if (_drillTracks.Count > 0)
            {
                await PlayTrackItemAsync(_drillTracks[0], _drillTracks);
            }
        }

        private async void OnDrillShuffleAllClicked(object sender, RoutedEventArgs e)
        {
            if (_drillTracks.Count > 0)
            {
                TrackItem pick = _drillTracks[_vizRng.Next(0, _drillTracks.Count)];
                await PlayTrackItemAsync(pick, _drillTracks);
            }
        }

        private async void OnHomeShufflePlayClicked(object sender, RoutedEventArgs e)
        {
            if (_allTracks.Count == 0)
            {
                SelectTab("Connect", true);
                return;
            }
            TrackItem pick = _allTracks[_vizRng.Next(0, _allTracks.Count)];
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

        private void OnToggleFavoriteClicked(object sender, RoutedEventArgs e)
        {
            PlaybackSnapshot snap = (_mode == AppPlaybackMode.RemoteControl && _remoteSnapshot != null)
                ? _remoteSnapshot
                : _engine.GetSnapshot();
            if (string.IsNullOrEmpty(snap.TrackId)) return;

            _library.ToggleFavorite(snap.TrackId);
            TxtStatFavs.Text = _library.LoadFavorites().Count.ToString();
            UpdateFavoriteButtons(snap.TrackId);
            if (_currentTab == "Favorites") ConfigureSongsPanelForTab("Favorites");
        }

        private void UpdateFavoriteButtons(string trackId)
        {
            bool isFav = !string.IsNullOrEmpty(trackId) && _library.IsFavorite(trackId);
            string sym = isFav ? "♥" : "♡";
            Brush col = (Brush)Application.Current.Resources[isFav ? "KairoAccent" : "KairoText"];
            BtnPillFav.Content = sym;
            BtnPillFav.Foreground = col;
            BtnNpFav.Content = sym;
            BtnNpFav.Foreground = col;
        }

        // ── KAIRO CONNECT LAN ─────────────────────────────────────────────
        private void RefreshPeersList()
        {
            List<PeerDevice> peers = _connect.GetPeersSnapshot();
            Dictionary<string, PeerDevice> incomingById = new Dictionary<string, PeerDevice>();
            for (int i = 0; i < peers.Count; i++)
            {
                peers[i].IsConnected = (_activePeer != null && peers[i].DeviceId == _activePeer.DeviceId);
                incomingById[peers[i].DeviceId] = peers[i];
            }

            // Remove peers that went offline
            for (int i = _peersCollection.Count - 1; i >= 0; i--)
            {
                if (!incomingById.ContainsKey(_peersCollection[i].DeviceId))
                {
                    _peersCollection.RemoveAt(i);
                }
            }

            // Update only when connection/pair status changed (do NOT recreate buttons on 2s UDP heartbeats!)
            for (int i = 0; i < peers.Count; i++)
            {
                PeerDevice p = peers[i];
                int existingIdx = -1;
                for (int j = 0; j < _peersCollection.Count; j++)
                {
                    if (_peersCollection[j].DeviceId == p.DeviceId)
                    {
                        existingIdx = j;
                        break;
                    }
                }

                if (existingIdx < 0)
                {
                    _peersCollection.Add(p);
                }
                else
                {
                    PeerDevice cur = _peersCollection[existingIdx];
                    if (cur.IsConnected != p.IsConnected || cur.IsPaired != p.IsPaired || cur.Ip != p.Ip || cur.Port != p.Port)
                    {
                        _peersCollection[existingIdx] = p;
                    }
                }
            }

            TxtStatPeers.Text = _peersCollection.Count.ToString();
            TxtNoPeersHint.Visibility = _peersCollection.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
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
            await _connect.SyncCollectionsFromPeerAsync(verified);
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

            _isDialogOpen = true;
            try
            {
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
            finally
            {
                _isDialogOpen = false;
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

        private async void OnSyncCollectionsClicked(object sender, RoutedEventArgs e)
        {
            if (_activePeer == null) return;
            bool ok = await _connect.SyncCollectionsFromPeerAsync(_activePeer);
            RebuildCombinedLibrary();
            TxtConnectStatus.Text = ok ? "Favoritos y playlists sincronizados." : "No se pudieron sincronizar colecciones.";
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

        private void UpdateModeIndicators()
        {
            if (_activePeer == null)
            {
                ActivePeerBanner.Visibility = Visibility.Collapsed;
                ConnectStatusDot.Visibility = Visibility.Collapsed;
                DacStatusDot.Visibility = Visibility.Collapsed;
                TxtMiniMode.Text = "XBOX";
                TxtDacPageMode.Text = "Xbox Console Audio (Stream / USB)";
                TxtEqStatus.Text = "Conecta tu PC o Linux en Dispositivos para aplicar curvas EQ 64-bit en tiempo real a tu DAC.";
                return;
            }

            ActivePeerBanner.Visibility = Visibility.Visible;
            ConnectStatusDot.Visibility = Visibility.Visible;
            DacStatusDot.Visibility = (_activePeer.Platform == "WINDOWS" || _activePeer.Platform == "LINUX") ? Visibility.Visible : Visibility.Collapsed;
            TxtActivePeerTitle.Text = "Conectado a " + _activePeer.DeviceName + " (" + _activePeer.Platform + ")";
            TxtEqStatus.Text = "Conectado a " + _activePeer.DeviceName + " — cualquier ajuste se aplica en vivo al DSP de 64 bits.";

            if (_mode == AppPlaybackMode.RemoteControl)
            {
                TxtActivePeerSub.Text = "Control Remoto activo: suena en " + _activePeer.DeviceName;
                TxtMiniMode.Text = "REMOTO";
                TxtDacPageMode.Text = "DAC Remoto: " + _activePeer.DeviceName + " (" + _activePeer.DacName + ")";
            }
            else
            {
                TxtActivePeerSub.Text = "Stream hacia Xbox: suena en tu TV desde " + _activePeer.DeviceName;
                TxtMiniMode.Text = "STREAM";
                TxtDacPageMode.Text = "Xbox Audio (Streaming desde " + _activePeer.DeviceName + ")";
            }
        }

        // ── PARAMETRIC EQ (DAC & EQ) ──────────────────────────────────────
        private async void OnRemoteEqPresetClicked(object sender, RoutedEventArgs e)
        {
            Button btn = sender as Button;
            string tag = btn != null ? btn.Tag as string : "FLAT";
            double[] gains = new double[10];

            if (tag == "FLAT")
            {
                _eqEnabled = false;
                _eqPreampDb = 0.0;
                _eqPresetName = "Flat (Bit-Perfect)";
            }
            else if (tag == "HARMAN")
            {
                _eqEnabled = true;
                _eqPreampDb = -2.5;
                _eqPresetName = "Harman Target";
                gains = new[] { 3.0, 2.5, 1.0, -0.5, -0.5, 0.5, 1.5, 2.0, 1.5, 1.0 };
            }
            else if (tag == "WARM")
            {
                _eqEnabled = true;
                _eqPreampDb = -2.0;
                _eqPresetName = "Warm Hi-Fi";
                gains = new[] { 2.5, 2.0, 1.5, 0.5, 0.0, -0.5, -1.0, -1.0, -0.5, 0.0 };
            }
            else if (tag == "BASS")
            {
                _eqEnabled = true;
                _eqPreampDb = -3.5;
                _eqPresetName = "Bass Boost";
                gains = new[] { 4.5, 4.0, 2.5, 1.0, 0.0, 0.0, 0.5, 1.0, 1.0, 0.5 };
            }
            else if (tag == "VOCAL")
            {
                _eqEnabled = true;
                _eqPreampDb = -2.0;
                _eqPresetName = "Vocal Clarity";
                gains = new[] { -1.5, -1.0, 0.0, 1.0, 2.5, 3.0, 2.0, 1.0, 0.5, 0.0 };
            }

            for (int i = 0; i < _eqBands.Count && i < gains.Length; i++)
            {
                _eqBands[i].GainDb = gains[i];
            }
            await PushEqToPeerAsync();
        }

        private async void OnEqBandMinusClicked(object sender, RoutedEventArgs e)
        {
            EqBandItem b = ((FrameworkElement)sender).Tag as EqBandItem;
            if (b == null) return;
            b.GainDb -= 1.0;
            _eqEnabled = true;
            _eqPresetName = "Custom";
            await PushEqToPeerAsync();
        }

        private async void OnEqBandPlusClicked(object sender, RoutedEventArgs e)
        {
            EqBandItem b = ((FrameworkElement)sender).Tag as EqBandItem;
            if (b == null) return;
            b.GainDb += 1.0;
            _eqEnabled = true;
            _eqPresetName = "Custom";
            await PushEqToPeerAsync();
        }

        private async Task PushEqToPeerAsync()
        {
            TxtEqPresetName.Text = _eqPresetName;
            if (_activePeer == null)
            {
                TxtEqStatus.Text = "Conecta tu PC o Linux en Dispositivos para enviar este ajuste (" + _eqPresetName + ").";
                return;
            }
            double[] g = new double[_eqBands.Count];
            for (int i = 0; i < _eqBands.Count; i++) g[i] = _eqBands[i].GainDb;

            bool ok = await _connect.SendRemoteEqAsync(_activePeer, _eqEnabled, _eqPreampDb, g, _eqPresetName);
            TxtEqStatus.Text = ok
                ? ("EQ aplicado en " + _activePeer.DeviceName + ": " + _eqPresetName)
                : ("No se pudo aplicar EQ en " + _activePeer.DeviceName);
        }

        // ── RIGHT PANEL & NOW PLAYING OVERLAY ─────────────────────────────
        private void OnRightModeLyricsClicked(object sender, RoutedEventArgs e)
        {
            _rightShowQueue = false;
            BtnRightLyrics.Style = (Style)Application.Current.Resources["KairoPrimaryButtonStyle"];
            BtnRightQueue.Style = (Style)Application.Current.Resources["KairoActionButtonStyle"];
            RightLyricsListView.Visibility = Visibility.Visible;
            RightQueueListView.Visibility = Visibility.Collapsed;
            TxtRightEmpty.Visibility = _displayedLyrics.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
        }

        private void OnRightModeQueueClicked(object sender, RoutedEventArgs e)
        {
            _rightShowQueue = true;
            BtnRightLyrics.Style = (Style)Application.Current.Resources["KairoActionButtonStyle"];
            BtnRightQueue.Style = (Style)Application.Current.Resources["KairoPrimaryButtonStyle"];
            RightLyricsListView.Visibility = Visibility.Collapsed;
            RightQueueListView.Visibility = Visibility.Visible;
            TxtRightEmpty.Visibility = Visibility.Collapsed;
        }

        private void OnOpenNowPlayingClicked(object sender, RoutedEventArgs e)
        {
            OpenNowPlayingOverlay();
        }

        private void OnCloseNowPlayingClicked(object sender, RoutedEventArgs e)
        {
            CloseNowPlayingOverlay();
        }

        private void OnNpOpenDacEqClicked(object sender, RoutedEventArgs e)
        {
            CloseNowPlayingOverlay();
            SelectTab("DacEq", true);
        }

        private void OpenNowPlayingOverlay()
        {
            OverlayNowPlaying.Visibility = Visibility.Visible;
            ApplyNpSubMode(_npMode);
            BtnNpPlayPause.Focus(FocusState.Programmatic);
        }

        private void CloseNowPlayingOverlay()
        {
            OverlayNowPlaying.Visibility = Visibility.Collapsed;
            BtnPillExpand.Focus(FocusState.Programmatic);
        }

        private void OnNpModeAlbumClicked(object sender, RoutedEventArgs e) { ApplyNpSubMode("ALBUM"); }
        private void OnNpModeLyricsClicked(object sender, RoutedEventArgs e) { ApplyNpSubMode("LYRICS"); }
        private void OnNpModeQueueClicked(object sender, RoutedEventArgs e) { ApplyNpSubMode("QUEUE"); }

        private void ApplyNpSubMode(string mode)
        {
            _npMode = mode;
            BtnNpModeAlbum.Style = (Style)Application.Current.Resources[mode == "ALBUM" ? "KairoPrimaryButtonStyle" : "KairoActionButtonStyle"];
            BtnNpModeLyrics.Style = (Style)Application.Current.Resources[mode == "LYRICS" ? "KairoPrimaryButtonStyle" : "KairoActionButtonStyle"];
            BtnNpModeQueue.Style = (Style)Application.Current.Resources[mode == "QUEUE" ? "KairoPrimaryButtonStyle" : "KairoActionButtonStyle"];

            if (mode == "ALBUM")
            {
                NpRightPane.Visibility = Visibility.Collapsed;
                NpRightColumnDef.Width = new GridLength(0);
            }
            else
            {
                NpRightPane.Visibility = Visibility.Visible;
                NpRightColumnDef.Width = new GridLength(1, GridUnitType.Star);
                bool showQueue = (mode == "QUEUE");
                NpLyricsListView.Visibility = showQueue ? Visibility.Collapsed : Visibility.Visible;
                NpQueueListView.Visibility = showQueue ? Visibility.Visible : Visibility.Collapsed;
                TxtNpLyricsEmpty.Visibility = (!showQueue && _displayedLyrics.Count == 0) ? Visibility.Visible : Visibility.Collapsed;
            }
        }

        private void OnLyricSyncMinusClicked(object sender, RoutedEventArgs e)
        {
            _lyricOffsetMs -= 500;
            TxtNpLyricOffset.Text = (_lyricOffsetMs / 1000.0).ToString("0.0") + "s";
            _lastActiveLyricIdx = -1;
        }

        private void OnLyricSyncPlusClicked(object sender, RoutedEventArgs e)
        {
            _lyricOffsetMs += 500;
            TxtNpLyricOffset.Text = (_lyricOffsetMs / 1000.0).ToString("+0.0;-0.0;0.0") + "s";
            _lastActiveLyricIdx = -1;
        }

        private async void OnSearchLrclibDialogClicked(object sender, RoutedEventArgs e)
        {
            PlaybackSnapshot snap = (_mode == AppPlaybackMode.RemoteControl && _remoteSnapshot != null)
                ? _remoteSnapshot
                : _engine.GetSnapshot();

            StackPanel panel = new StackPanel();
            panel.Spacing = 10;

            TextBox queryBox = new TextBox();
            queryBox.PlaceholderText = "Artista + Título";
            queryBox.Text = ((snap.Artist ?? "") + " " + (snap.Title == "Not Playing" ? "" : snap.Title)).Trim();
            panel.Children.Add(queryBox);

            _isDialogOpen = true;
            try
            {
                ContentDialog dlg = new ContentDialog();
                dlg.Title = "Buscar letra en LRCLIB";
                dlg.Content = panel;
                dlg.PrimaryButtonText = "Buscar";
                dlg.CloseButtonText = "Cancelar";
                dlg.DefaultButton = ContentDialogButton.Primary;

                ContentDialogResult res = await dlg.ShowAsync();
                if (res == ContentDialogResult.Primary && !string.IsNullOrWhiteSpace(queryBox.Text))
                {
                    LyricsResult lr = await _lyrics.SearchLyricsByQueryAsync(queryBox.Text);
                    if (lr.Lines.Count > 0)
                    {
                        _manualOverrideLyrics = lr.Lines;
                        _manualOverrideTrackId = snap.TrackId;
                        _lastLyricsSignature = "";
                    }
                }
            }
            finally
            {
                _isDialogOpen = false;
            }
        }

        // ── TRANSPORT ACTIONS ─────────────────────────────────────────────
        private async void OnPlayPauseClicked(object sender, RoutedEventArgs e) { await TogglePlayPauseAsync(); }
        private async void OnPrevClicked(object sender, RoutedEventArgs e) { await PreviousTrackAsync(); }
        private async void OnNextClicked(object sender, RoutedEventArgs e) { await NextTrackAsync(); }
        private async void OnVolDownClicked(object sender, RoutedEventArgs e) { await StepVolumeAsync(-5); }
        private async void OnVolUpClicked(object sender, RoutedEventArgs e) { await StepVolumeAsync(5); }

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

        private async void OnSeekBack10Clicked(object sender, RoutedEventArgs e)
        {
            await SeekRelativeAsync(-10000);
        }

        private async void OnSeekForward10Clicked(object sender, RoutedEventArgs e)
        {
            await SeekRelativeAsync(10000);
        }

        private async Task SeekRelativeAsync(long deltaMs)
        {
            PlaybackSnapshot snap = (_mode == AppPlaybackMode.RemoteControl && _remoteSnapshot != null)
                ? _remoteSnapshot
                : _engine.GetSnapshot();
            long target = Math.Max(0, snap.PositionMs + deltaMs);
            if (snap.DurationMs > 0 && target > snap.DurationMs) target = snap.DurationMs;

            if (_mode == AppPlaybackMode.RemoteControl && _activePeer != null)
            {
                JsonObject extra = new JsonObject();
                extra["positionMs"] = JsonValue.CreateNumberValue(target);
                await _connect.SendRemoteCommandAsync(_activePeer, "seek", extra);
            }
            else
            {
                _engine.SeekMilliseconds(target);
            }
        }

        private async void OnSeekSliderChanged(object sender, PointerRoutedEventArgs e) { await ApplySliderSeekAsync(); }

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

        // ── RENDER SNAPSHOT ───────────────────────────────────────────────
        private async void RenderSnapshot(PlaybackSnapshot snap)
        {
            if (snap == null) return;

            if (snap.TrackId != _lastTrackId)
            {
                _lastTrackId = snap.TrackId ?? "";
                if (_manualOverrideTrackId != _lastTrackId)
                {
                    _manualOverrideLyrics = null;
                    _manualOverrideTrackId = "";
                }
                UpdateFavoriteButtons(_lastTrackId);
            }

            TxtSrcBadge.Text = string.IsNullOrEmpty(snap.SourceBadge) ? "IDLE" : snap.SourceBadge;
            TxtDspBadge.Text = string.IsNullOrEmpty(snap.DspBadge) ? (_eqEnabled ? _eqPresetName : "BYPASS") : snap.DspBadge;
            TxtOutBadge.Text = string.IsNullOrEmpty(snap.OutBadge) ? "XBOX" : snap.OutBadge;
            TxtDacBadge.Text = string.IsNullOrEmpty(snap.DacName) ? "Xbox Console Audio" : snap.DacName;

            if (snap.IsPlaying)
            {
                TxtStatusBadge.Text = "PLAYING";
                TxtStatusBadge.Foreground = (Brush)Application.Current.Resources["KairoGreen"];
                TxtTopStatus.Text = "PLAYING";
                TxtTopStatus.Foreground = (Brush)Application.Current.Resources["KairoGreen"];
                LedSrc.Fill = (Brush)Application.Current.Resources["KairoGreen"];
            }
            else if (snap.IsActive)
            {
                TxtStatusBadge.Text = "PAUSED";
                TxtStatusBadge.Foreground = (Brush)Application.Current.Resources["KairoGold"];
                TxtTopStatus.Text = "PAUSED";
                TxtTopStatus.Foreground = (Brush)Application.Current.Resources["KairoGold"];
                LedSrc.Fill = (Brush)Application.Current.Resources["KairoGold"];
            }
            else
            {
                TxtStatusBadge.Text = "STANDBY";
                TxtStatusBadge.Foreground = (Brush)Application.Current.Resources["KairoText2"];
                TxtTopStatus.Text = "STANDBY";
                TxtTopStatus.Foreground = (Brush)Application.Current.Resources["KairoText2"];
                LedSrc.Fill = (Brush)Application.Current.Resources["KairoTextMuted"];
            }

            string title = string.IsNullOrEmpty(snap.Title) || snap.Title == "Not Playing" ? "KAIRO" : snap.Title;
            string artistLine = string.IsNullOrEmpty(snap.Artist)
                ? snap.TransportLabel
                : (string.IsNullOrEmpty(snap.Album) ? snap.Artist : (snap.Artist + " — " + snap.Album));

            TxtMiniTitle.Text = title;
            TxtMiniArtist.Text = artistLine;
            TxtNpTitle.Text = string.IsNullOrEmpty(snap.Title) ? "Not Playing" : snap.Title;
            TxtNpArtist.Text = artistLine;
            TxtNpQuality.Text = string.IsNullOrEmpty(snap.QualityLabel) ? snap.TransportLabel : (snap.QualityLabel + " • " + snap.TransportLabel);

            string playIcon = snap.IsPlaying ? "⏸" : "▶";
            BtnMiniPlayPause.Content = playIcon;
            BtnNpPlayPause.Content = playIcon;

            BtnNpShuffle.Content = "SHF: " + snap.ShuffleMode;
            BtnNpRepeat.Content = "RPT: " + snap.RepeatMode;

            string volText = snap.Muted ? "MUTE" : (snap.VolumePercent + "%");
            TxtMiniVolume.Text = volText;
            TxtNpVolume.Text = volText;
            TxtDacVolume.Text = volText;
            BtnNpMute.Content = snap.Muted ? "🔇" : "🔊";

            double pct = (snap.DurationMs > 0)
                ? Math.Min(100.0, Math.Max(0.0, (snap.PositionMs * 100.0) / snap.DurationMs))
                : 0.0;
            MiniProgressBar.Value = pct;
            if (!_isUserSeeking && !ReferenceEquals(FocusManager.GetFocusedElement(), NpSeekSlider))
            {
                NpSeekSlider.Value = pct;
            }

            TxtNpElapsed.Text = TrackItem.FormatMs(snap.PositionMs);
            TxtNpTotal.Text = TrackItem.FormatMs(snap.DurationMs);

            // Queue update
            string qSig = snap.TrackId + "|" + snap.Queue.Count + "|" + (snap.Queue.Count > 0 ? snap.Queue[0].TrackId : "");
            if (qSig != _lastQueueSignature)
            {
                _lastQueueSignature = qSig;
                RightQueueListView.ItemsSource = snap.Queue;
                NpQueueListView.ItemsSource = snap.Queue;
            }

            // Artwork update
            string artKey = snap.TrackId + "|" + snap.ArtworkUrl;
            if (artKey != _lastArtworkKey)
            {
                _lastArtworkKey = artKey;
                await UpdateArtworkImagesAsync(snap);
            }

            // Lyrics update
            List<LyricLine> activeLyricsSource = (_manualOverrideLyrics != null && _manualOverrideTrackId == snap.TrackId)
                ? _manualOverrideLyrics
                : snap.Lyrics;

            string lyrSig = snap.TrackId + "|" + activeLyricsSource.Count + "|" + (_manualOverrideLyrics != null ? "M" : "A");
            if (lyrSig != _lastLyricsSignature)
            {
                _lastLyricsSignature = lyrSig;
                _lastActiveLyricIdx = -1;
                _displayedLyrics = new List<LyricLine>(activeLyricsSource);
                RightLyricsListView.ItemsSource = _displayedLyrics;
                NpLyricsListView.ItemsSource = _displayedLyrics;
                TxtRightEmpty.Visibility = (!_rightShowQueue && _displayedLyrics.Count == 0) ? Visibility.Visible : Visibility.Collapsed;
                TxtNpLyricsEmpty.Visibility = (_npMode == "LYRICS" && _displayedLyrics.Count == 0) ? Visibility.Visible : Visibility.Collapsed;
            }

            if (_displayedLyrics.Count > 0 && (snap.LyricsSynced || _manualOverrideLyrics != null))
            {
                long adjustedPos = snap.PositionMs + _lyricOffsetMs;
                int activeIdx = -1;
                for (int i = 0; i < _displayedLyrics.Count; i++)
                {
                    if (_displayedLyrics[i].TimeMs <= adjustedPos + 250)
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
                        try
                        {
                            RightLyricsListView.ScrollIntoView(_displayedLyrics[activeIdx], ScrollIntoViewAlignment.Leading);
                            NpLyricsListView.ScrollIntoView(_displayedLyrics[activeIdx], ScrollIntoViewAlignment.Leading);
                        }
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
