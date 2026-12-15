using System;
using System.Collections.Generic;
using System.IO;
using System.Net.Http;
using System.Threading;
using System.Threading.Tasks;
using KAIROPlayer.Xbox.Models;
using Windows.Media;
using Windows.Media.Core;
using Windows.Media.Playback;
using Windows.Storage;
using Windows.Storage.Streams;

namespace KAIROPlayer.Xbox.Services
{
    public sealed class AudioEngineService
    {
        private readonly MediaPlayer _player;
        private readonly SystemMediaTransportControls _smtc;
        private readonly LyricsService _lyricsService;
        private readonly LocalLibraryService _libraryService;
        private readonly object _stateLock = new object();
        private readonly Random _rng = new Random();
        private readonly HttpClient _streamHttp = new HttpClient();

        private List<TrackItem> _queue = new List<TrackItem>();
        private int _queueIndex = -1;
        private TrackItem _currentTrack;
        private string _shuffleMode = "OFF";
        private string _repeatMode = "OFF";
        private int _volumePercent = 100;
        private bool _muted;
        private long _pendingSeekMs;
        private List<LyricLine> _currentLyrics = new List<LyricLine>();
        private bool _lyricsSynced;
        private int _lyricsGeneration;
        private int _playGeneration;
        private CancellationTokenSource _downloadCts;
        private string _statusMessage = "";

        public event Action StateChanged;

        public AudioEngineService(LocalLibraryService libraryService, LyricsService lyricsService)
        {
            _libraryService = libraryService;
            _lyricsService = lyricsService;
            _streamHttp.Timeout = TimeSpan.FromSeconds(45);

            _player = new MediaPlayer();
            _player.AudioCategory = MediaPlayerAudioCategory.Media;
            _player.AutoPlay = true;
            _player.Volume = 1.0;

            try
            {
                _player.CommandManager.IsEnabled = false;
                _smtc = _player.SystemMediaTransportControls;
                if (_smtc != null)
                {
                    _smtc.IsEnabled = true;
                    _smtc.IsPlayEnabled = true;
                    _smtc.IsPauseEnabled = true;
                    _smtc.IsNextEnabled = true;
                    _smtc.IsPreviousEnabled = true;
                    _smtc.ButtonPressed += OnSmtcButtonPressed;
                }
            }
            catch
            {
                _smtc = null;
            }

            _player.MediaOpened += OnMediaOpened;
            _player.MediaEnded += OnMediaEnded;
            _player.MediaFailed += OnMediaFailed;
            _player.PlaybackSession.PlaybackStateChanged += OnPlaybackStateChanged;
        }

        private void OnSmtcButtonPressed(SystemMediaTransportControls sender, SystemMediaTransportControlsButtonPressedEventArgs args)
        {
            switch (args.Button)
            {
                case SystemMediaTransportControlsButton.Play:
                    SetPaused(false);
                    break;
                case SystemMediaTransportControlsButton.Pause:
                    SetPaused(true);
                    break;
                case SystemMediaTransportControlsButton.Next:
                    Next();
                    break;
                case SystemMediaTransportControlsButton.Previous:
                    Previous();
                    break;
            }
        }

        private void OnMediaOpened(MediaPlayer sender, object args)
        {
            long seekMs = Interlocked.Exchange(ref _pendingSeekMs, 0);
            if (seekMs > 0)
            {
                try
                {
                    sender.PlaybackSession.Position = TimeSpan.FromMilliseconds(seekMs);
                }
                catch
                {
                    // Ignore seek errors on unseekable streams
                }
            }
            RaiseStateChanged();
        }

        private void OnMediaEnded(MediaPlayer sender, object args)
        {
            TrackItem nextToPlay = null;
            lock (_stateLock)
            {
                if (_queue.Count == 0) return;

                if (_repeatMode == "ONE" && _queueIndex >= 0 && _queueIndex < _queue.Count)
                {
                    nextToPlay = _queue[_queueIndex];
                }
                else if (_shuffleMode == "ON" && _queue.Count > 1)
                {
                    int nextIdx = _rng.Next(0, _queue.Count);
                    if (nextIdx == _queueIndex) nextIdx = (_queueIndex + 1) % _queue.Count;
                    _queueIndex = nextIdx;
                    nextToPlay = _queue[_queueIndex];
                }
                else if (_queueIndex + 1 < _queue.Count)
                {
                    _queueIndex += 1;
                    nextToPlay = _queue[_queueIndex];
                }
                else if (_repeatMode == "ALL")
                {
                    _queueIndex = 0;
                    nextToPlay = _queue[0];
                }
            }

            if (nextToPlay != null)
            {
                StartTrackInternal(nextToPlay, 0);
            }
            else
            {
                RaiseStateChanged();
            }
        }

        private void OnMediaFailed(MediaPlayer sender, MediaPlayerFailedEventArgs args)
        {
            lock (_stateLock)
            {
                _statusMessage = "Error audio: " + (args != null && !string.IsNullOrEmpty(args.ErrorMessage) ? args.ErrorMessage : "Formato no soportado");
            }
            RaiseStateChanged();
        }

        private void OnPlaybackStateChanged(MediaPlaybackSession sender, object args)
        {
            MediaPlaybackState st = sender.PlaybackState;
            if (_smtc != null)
            {
                try
                {
                    switch (st)
                    {
                        case MediaPlaybackState.Playing:
                            _smtc.PlaybackStatus = MediaPlaybackStatus.Playing;
                            break;
                        case MediaPlaybackState.Paused:
                            _smtc.PlaybackStatus = MediaPlaybackStatus.Paused;
                            break;
                        case MediaPlaybackState.Buffering:
                        case MediaPlaybackState.Opening:
                            _smtc.PlaybackStatus = MediaPlaybackStatus.Changing;
                            break;
                        default:
                            _smtc.PlaybackStatus = MediaPlaybackStatus.Stopped;
                            break;
                    }
                }
                catch
                {
                    // Ignore SMTC state update errors
                }
            }
            RaiseStateChanged();
        }

        public void PlayTrack(TrackItem track, List<TrackItem> contextQueue, long startPositionMs)
        {
            if (track == null) return;
            lock (_stateLock)
            {
                if (contextQueue != null && contextQueue.Count > 0)
                {
                    _queue = new List<TrackItem>(contextQueue);
                }
                else if (_queue.Count == 0)
                {
                    _queue.Add(track);
                }

                int foundIdx = -1;
                for (int i = 0; i < _queue.Count; i++)
                {
                    if (_queue[i].Id == track.Id)
                    {
                        foundIdx = i;
                        break;
                    }
                }
                if (foundIdx < 0)
                {
                    _queue.Insert(0, track);
                    foundIdx = 0;
                }
                _queueIndex = foundIdx;
            }
            StartTrackInternal(track, startPositionMs);
        }

        public void AddToQueue(TrackItem track)
        {
            if (track == null) return;
            lock (_stateLock)
            {
                _queue.Add(track);
            }
            RaiseStateChanged();
        }

        public void JumpToQueueIndex(int index)
        {
            TrackItem target = null;
            lock (_stateLock)
            {
                if (index >= 0 && index < _queue.Count)
                {
                    _queueIndex = index;
                    target = _queue[index];
                }
            }
            if (target != null)
            {
                StartTrackInternal(target, 0);
            }
        }

        private void StartTrackInternal(TrackItem track, long startPositionMs)
        {
            int playGen = Interlocked.Increment(ref _playGeneration);
            CancellationTokenSource newCts = new CancellationTokenSource();
            CancellationTokenSource oldCts = Interlocked.Exchange(ref _downloadCts, newCts);
            if (oldCts != null)
            {
                try { oldCts.Cancel(); oldCts.Dispose(); } catch { }
            }

            lock (_stateLock)
            {
                _currentTrack = track;
                _currentLyrics = new List<LyricLine>();
                _lyricsSynced = false;
                _statusMessage = track.IsLocal ? "" : "Cargando pista por LAN...";
            }

            Interlocked.Exchange(ref _pendingSeekMs, startPositionMs);

            if (track.IsLocal && track.LocalFile != null)
            {
                try
                {
                    MediaSource src = MediaSource.CreateFromStorageFile(track.LocalFile);
                    _player.Source = src;
                    _player.Play();
                }
                catch (Exception ex)
                {
                    lock (_stateLock) { _statusMessage = "Error archivo local: " + ex.Message; }
                }
            }
            else
            {
                try { _player.Pause(); } catch { }
                DownloadAndPlayRemoteAsync(track, startPositionMs, playGen, newCts.Token);
            }

            UpdateSmtcMetadata(track);
            int gen = Interlocked.Increment(ref _lyricsGeneration);
            LoadLyricsInBackground(track, gen);
            RaiseStateChanged();
        }

        private async void DownloadAndPlayRemoteAsync(TrackItem track, long startPositionMs, int playGen, CancellationToken ct)
        {
            try
            {
                string streamUrl = track.BuildStreamUrl();
                if (string.IsNullOrEmpty(streamUrl))
                {
                    lock (_stateLock) { _statusMessage = "Error LAN: URL de stream vacía"; }
                    RaiseStateChanged();
                    return;
                }

                using (HttpRequestMessage req = new HttpRequestMessage(HttpMethod.Get, streamUrl))
                {
                    if (!string.IsNullOrEmpty(track.RemoteToken))
                    {
                        req.Headers.TryAddWithoutValidation("X-HiFi-Token", track.RemoteToken);
                    }

                    using (HttpResponseMessage resp = await _streamHttp.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, ct))
                    {
                        if (!resp.IsSuccessStatusCode)
                        {
                            int code = (int)resp.StatusCode;
                            lock (_stateLock)
                            {
                                _statusMessage = (code == 401 || code == 403)
                                    ? "Error 401: Empareja este equipo en Dispositivos"
                                    : ("Error LAN HTTP " + code);
                            }
                            RaiseStateChanged();
                            return;
                        }

                        string mime = resp.Content.Headers.ContentType != null ? resp.Content.Headers.ContentType.MediaType : "";
                        string ext = ResolveAudioExtension(mime, track.Extension);
                        StorageFolder tempFolder = ApplicationData.Current.TemporaryFolder;
                        string fileName = "kairo_stream_" + playGen + ext;
                        StorageFile tempFile = await tempFolder.CreateFileAsync(fileName, CreationCollisionOption.ReplaceExisting);

                        using (Stream netStream = await resp.Content.ReadAsStreamAsync())
                        using (Stream fileStream = await tempFile.OpenStreamForWriteAsync())
                        {
                            await netStream.CopyToAsync(fileStream, 65536, ct);
                            await fileStream.FlushAsync(ct);
                        }

                        if (ct.IsCancellationRequested || playGen != Volatile.Read(ref _playGeneration))
                        {
                            try { await tempFile.DeleteAsync(); } catch { }
                            return;
                        }

                        Interlocked.Exchange(ref _pendingSeekMs, startPositionMs);
                        lock (_stateLock) { _statusMessage = ""; }

                        MediaSource src = MediaSource.CreateFromStorageFile(tempFile);
                        _player.Source = src;
                        _player.Play();
                        RaiseStateChanged();

                        CleanupOldTempStreamsAsync(tempFolder, fileName);
                    }
                }
            }
            catch (OperationCanceledException)
            {
                // Superseded by newer track
            }
            catch (Exception ex)
            {
                if (playGen == Volatile.Read(ref _playGeneration))
                {
                    lock (_stateLock) { _statusMessage = "Error stream LAN: " + ex.Message; }
                    RaiseStateChanged();
                }
            }
        }

        private static string ResolveAudioExtension(string mime, string trackExt)
        {
            string m = (mime ?? "").ToLowerInvariant();
            if (m.Contains("flac")) return ".flac";
            if (m.Contains("mpeg") || m.Contains("mp3")) return ".mp3";
            if (m.Contains("wav")) return ".wav";
            if (m.Contains("mp4") || m.Contains("m4a") || m.Contains("alac")) return ".m4a";
            if (m.Contains("ogg") || m.Contains("opus")) return ".ogg";
            if (m.Contains("aac")) return ".aac";
            if (m.Contains("wma")) return ".wma";

            string e = (trackExt ?? "").Trim().TrimStart('.').ToLowerInvariant();
            if (!string.IsNullOrEmpty(e)) return "." + e;
            return ".flac";
        }

        private static async void CleanupOldTempStreamsAsync(StorageFolder folder, string keepFileName)
        {
            try
            {
                IReadOnlyList<StorageFile> files = await folder.GetFilesAsync();
                for (int i = 0; i < files.Count; i++)
                {
                    StorageFile f = files[i];
                    if (f.Name.StartsWith("kairo_stream_", StringComparison.OrdinalIgnoreCase) &&
                        !string.Equals(f.Name, keepFileName, StringComparison.OrdinalIgnoreCase))
                    {
                        try { await f.DeleteAsync(); } catch { }
                    }
                }
            }
            catch { }
        }

        private async void UpdateSmtcMetadata(TrackItem track)
        {
            if (_smtc == null) return;
            try
            {
                SystemMediaTransportControlsDisplayUpdater updater = _smtc.DisplayUpdater;
                updater.Type = MediaPlaybackType.Music;
                updater.MusicProperties.Title = track.Title ?? "KAIRO Player";
                updater.MusicProperties.Artist = track.Artist ?? "";
                updater.MusicProperties.AlbumTitle = track.Album ?? "";

                if (!track.IsLocal && !string.IsNullOrEmpty(track.ArtworkUrl))
                {
                    updater.Thumbnail = RandomAccessStreamReference.CreateFromUri(new Uri(track.ArtworkUrl));
                }
                else if (track.IsLocal && track.LocalFile != null)
                {
                    using (var thumb = await track.LocalFile.GetThumbnailAsync(Windows.Storage.FileProperties.ThumbnailMode.MusicView, 300))
                    {
                        if (thumb != null && thumb.Size > 0)
                        {
                            updater.Thumbnail = RandomAccessStreamReference.CreateFromStream(thumb);
                        }
                        else
                        {
                            updater.Thumbnail = null;
                        }
                    }
                }
                else
                {
                    updater.Thumbnail = null;
                }
                updater.Update();
            }
            catch
            {
                // Non-fatal SMTC metadata update failure
            }
        }

        private async void LoadLyricsInBackground(TrackItem track, int generation)
        {
            try
            {
                LyricsResult res = await _lyricsService.GetLyricsAsync(
                    track.Id, track.Title, track.Artist, track.Album, track.DurationMs);
                if (generation != Volatile.Read(ref _lyricsGeneration)) return;

                lock (_stateLock)
                {
                    if (_currentTrack != null && _currentTrack.Id == track.Id)
                    {
                        _currentLyrics = res.Lines ?? new List<LyricLine>();
                        _lyricsSynced = res.Synced;
                    }
                }
                RaiseStateChanged();
            }
            catch
            {
                // Ignore lyric load errors
            }
        }

        public void TogglePlayPause()
        {
            MediaPlaybackState st = _player.PlaybackSession.PlaybackState;
            if (st == MediaPlaybackState.Playing)
            {
                _player.Pause();
            }
            else if (_currentTrack != null)
            {
                _player.Play();
            }
            else
            {
                TrackItem first = null;
                lock (_stateLock)
                {
                    if (_queue.Count > 0)
                    {
                        _queueIndex = 0;
                        first = _queue[0];
                    }
                }
                if (first != null) StartTrackInternal(first, 0);
            }
            RaiseStateChanged();
        }

        public void SetPaused(bool paused)
        {
            if (paused) _player.Pause();
            else if (_currentTrack != null) _player.Play();
            RaiseStateChanged();
        }

        public void Next()
        {
            TrackItem next = null;
            lock (_stateLock)
            {
                if (_queue.Count == 0) return;
                if (_shuffleMode == "ON" && _queue.Count > 1)
                {
                    int idx = _rng.Next(0, _queue.Count);
                    if (idx == _queueIndex) idx = (_queueIndex + 1) % _queue.Count;
                    _queueIndex = idx;
                }
                else
                {
                    _queueIndex = (_queueIndex + 1) % _queue.Count;
                }
                next = _queue[_queueIndex];
            }
            if (next != null) StartTrackInternal(next, 0);
        }

        public void Previous()
        {
            try
            {
                if (_player.PlaybackSession.Position.TotalSeconds > 3.5)
                {
                    _player.PlaybackSession.Position = TimeSpan.Zero;
                    RaiseStateChanged();
                    return;
                }
            }
            catch { }

            TrackItem prev = null;
            lock (_stateLock)
            {
                if (_queue.Count == 0) return;
                _queueIndex = (_queueIndex - 1 + _queue.Count) % _queue.Count;
                prev = _queue[_queueIndex];
            }
            if (prev != null) StartTrackInternal(prev, 0);
        }

        public void SeekMilliseconds(long ms)
        {
            if (ms < 0) ms = 0;
            try
            {
                if (_player.PlaybackSession.CanSeek)
                {
                    _player.PlaybackSession.Position = TimeSpan.FromMilliseconds(ms);
                }
            }
            catch { }
            RaiseStateChanged();
        }

        public void SetVolumePercent(int percent)
        {
            if (percent < 0) percent = 0;
            if (percent > 100) percent = 100;
            _volumePercent = percent;
            _player.Volume = percent / 100.0;
            RaiseStateChanged();
        }

        public void StepVolume(int delta)
        {
            SetVolumePercent(_volumePercent + delta);
        }

        public void SetMuted(bool muted)
        {
            _muted = muted;
            _player.IsMuted = muted;
            RaiseStateChanged();
        }

        public void ToggleMute()
        {
            SetMuted(!_muted);
        }

        public void CycleShuffle()
        {
            lock (_stateLock)
            {
                _shuffleMode = (_shuffleMode == "ON") ? "OFF" : "ON";
            }
            RaiseStateChanged();
        }

        public void CycleRepeat()
        {
            lock (_stateLock)
            {
                if (_repeatMode == "OFF") _repeatMode = "ALL";
                else if (_repeatMode == "ALL") _repeatMode = "ONE";
                else _repeatMode = "OFF";
            }
            RaiseStateChanged();
        }

        public PlaybackSnapshot GetSnapshot()
        {
            PlaybackSnapshot snap = new PlaybackSnapshot();
            MediaPlaybackState pState = MediaPlaybackState.None;
            long posMs = 0;
            long natDurMs = 0;
            try
            {
                pState = _player.PlaybackSession.PlaybackState;
                posMs = (long)_player.PlaybackSession.Position.TotalMilliseconds;
                natDurMs = (long)_player.PlaybackSession.NaturalDuration.TotalMilliseconds;
            }
            catch { }

            lock (_stateLock)
            {
                snap.IsPlaying = (pState == MediaPlaybackState.Playing);
                snap.IsActive = (pState == MediaPlaybackState.Playing || pState == MediaPlaybackState.Paused || pState == MediaPlaybackState.Buffering);
                snap.PositionMs = Math.Max(0, posMs);
                snap.VolumePercent = _volumePercent;
                snap.Muted = _muted;
                snap.ShuffleMode = _shuffleMode;
                snap.RepeatMode = _repeatMode;
                snap.DacName = "Xbox Console Audio";
                snap.IsRemoteControl = false;

                if (_currentTrack != null)
                {
                    snap.TrackId = _currentTrack.Id;
                    snap.Title = _currentTrack.Title;
                    snap.Artist = _currentTrack.Artist;
                    snap.Album = _currentTrack.Album;
                    snap.DurationMs = natDurMs > 0 ? natDurMs : _currentTrack.DurationMs;
                    snap.QualityLabel = _currentTrack.QualityBadge + (_currentTrack.SampleRateHz > 0 ? (" • " + (_currentTrack.SampleRateHz / 1000.0).ToString("0.#") + " kHz") : "");
                    snap.TransportLabel = !string.IsNullOrEmpty(_statusMessage)
                        ? _statusMessage
                        : (_currentTrack.IsLocal ? "Xbox USB / Local Audio" : "KAIRO LAN Stream -> Xbox");
                    snap.ArtworkUrl = _currentTrack.ArtworkUrl;
                    snap.SourceBadge = _currentTrack.QualityBadge;
                    snap.DspBadge = _currentTrack.IsLocal ? "LOCAL" : "STREAM";
                    snap.OutBadge = "XBOX";
                }
                else
                {
                    snap.Title = "Not Playing";
                    snap.TransportLabel = "Listo en Xbox";
                    snap.SourceBadge = "IDLE";
                    snap.DspBadge = "DIRECT";
                    snap.OutBadge = "XBOX";
                }

                for (int i = 0; i < _queue.Count; i++)
                {
                    TrackItem q = _queue[i];
                    QueueEntry qe = new QueueEntry();
                    qe.Index = i;
                    qe.TrackId = q.Id;
                    qe.Title = q.Title;
                    qe.Artist = q.Artist;
                    qe.Album = q.Album;
                    qe.Quality = q.QualityBadge;
                    qe.DurationMs = q.DurationMs;
                    qe.IsCurrent = (i == _queueIndex);
                    snap.Queue.Add(qe);
                }

                snap.LyricsSynced = _lyricsSynced;
                for (int i = 0; i < _currentLyrics.Count; i++)
                {
                    snap.Lyrics.Add(_currentLyrics[i]);
                }
            }

            return snap;
        }

        private void RaiseStateChanged()
        {
            Action h = StateChanged;
            if (h != null) h();
        }
    }
}
