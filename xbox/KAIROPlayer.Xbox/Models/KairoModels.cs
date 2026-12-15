using System;
using System.Collections.Generic;
using System.ComponentModel;
using Windows.Storage;
using Windows.UI.Xaml.Media;
using Windows.UI.Xaml.Media.Imaging;

namespace KAIROPlayer.Xbox.Models
{
    public enum AppPlaybackMode
    {
        XboxLocalAndStream = 0,
        RemoteControl = 1
    }

    public sealed class TrackItem
    {
        public string Id { get; set; }
        public string Title { get; set; }
        public string Artist { get; set; }
        public string Album { get; set; }
        public string Genre { get; set; }
        public string Extension { get; set; }
        public long DurationMs { get; set; }
        public int SampleRateHz { get; set; }
        public int BitDepth { get; set; }
        public string QualityBadge { get; set; }
        public string QualityTier { get; set; }
        public bool IsLocal { get; set; }
        public StorageFile LocalFile { get; set; }
        public string FilePath { get; set; }
        public string RemotePeerIp { get; set; }
        public int RemotePeerPort { get; set; }
        public string RemoteToken { get; set; }
        public string ArtworkUrl { get; set; }

        public TrackItem()
        {
            Id = string.Empty;
            Title = string.Empty;
            Artist = string.Empty;
            Album = string.Empty;
            Genre = string.Empty;
            Extension = string.Empty;
            QualityBadge = "PCM";
            QualityTier = "SQ";
            FilePath = string.Empty;
            RemotePeerIp = string.Empty;
            RemotePeerPort = 47821;
            RemoteToken = string.Empty;
            ArtworkUrl = string.Empty;
        }

        public bool IsHiRes
        {
            get { return SampleRateHz > 48000 || BitDepth > 16; }
        }

        public string SourceTag
        {
            get { return IsLocal ? "USB / LOCAL" : "LAN STREAM"; }
        }

        public string SubtitleText
        {
            get
            {
                string a = string.IsNullOrEmpty(Artist) ? "Artista desconocido" : Artist;
                string al = string.IsNullOrEmpty(Album) ? "" : (" • " + Album);
                return a + al;
            }
        }

        public string DisplayDuration
        {
            get { return FormatMs(DurationMs); }
        }

        public ImageSource ArtworkImage
        {
            get
            {
                if (string.IsNullOrEmpty(ArtworkUrl)) return null;
                try { return new BitmapImage(new Uri(ArtworkUrl)); }
                catch { return null; }
            }
        }

        public string BuildStreamUrl()
        {
            if (IsLocal || string.IsNullOrEmpty(RemotePeerIp))
            {
                return string.Empty;
            }
            string url = "http://" + RemotePeerIp + ":" + RemotePeerPort + "/api/stream?id=" + Uri.EscapeDataString(Id ?? "");
            if (!string.IsNullOrEmpty(RemoteToken))
            {
                url += "&token=" + Uri.EscapeDataString(RemoteToken);
            }
            return url;
        }

        public static string FormatMs(long ms)
        {
            if (ms <= 0)
            {
                return "0:00";
            }
            long totalSec = ms / 1000;
            long mins = totalSec / 60;
            long secs = totalSec % 60;
            return mins + ":" + secs.ToString("00");
        }
    }

    public sealed class AlbumGroup
    {
        public string Key { get; set; }
        public string Title { get; set; }
        public string Artist { get; set; }
        public string ArtworkUrl { get; set; }
        public TrackItem SampleTrack { get; set; }
        public List<TrackItem> Tracks { get; set; }

        public AlbumGroup()
        {
            Key = string.Empty;
            Title = string.Empty;
            Artist = string.Empty;
            ArtworkUrl = string.Empty;
            Tracks = new List<TrackItem>();
        }

        public int TrackCount
        {
            get { return Tracks.Count; }
        }

        public string CountLabel
        {
            get { return Tracks.Count == 1 ? "1 pista" : (Tracks.Count + " pistas"); }
        }

        public bool IsHiRes
        {
            get
            {
                for (int i = 0; i < Tracks.Count; i++)
                {
                    if (Tracks[i].IsHiRes) return true;
                }
                return false;
            }
        }

        public string TierLabel
        {
            get { return IsHiRes ? "HR" : "SQ"; }
        }

        public ImageSource ArtworkImage
        {
            get
            {
                if (string.IsNullOrEmpty(ArtworkUrl)) return null;
                try { return new BitmapImage(new Uri(ArtworkUrl)); }
                catch { return null; }
            }
        }
    }

    public sealed class PeerDevice
    {
        public string DeviceId { get; set; }
        public string DeviceName { get; set; }
        public string Platform { get; set; }
        public string Ip { get; set; }
        public int Port { get; set; }
        public string DacName { get; set; }
        public bool IsPlaying { get; set; }
        public string TrackTitle { get; set; }
        public string TrackArtist { get; set; }
        public DateTime LastSeenUtc { get; set; }
        public bool IsPaired { get; set; }
        public bool IsConnected { get; set; }

        public PeerDevice()
        {
            DeviceId = string.Empty;
            DeviceName = "Dispositivo KAIRO";
            Platform = "PC";
            Ip = string.Empty;
            Port = 47821;
            DacName = string.Empty;
            TrackTitle = string.Empty;
            TrackArtist = string.Empty;
            LastSeenUtc = DateTime.UtcNow;
        }

        public string Subtitle
        {
            get
            {
                string dac = string.IsNullOrEmpty(DacName) ? Platform : DacName;
                string now = string.IsNullOrEmpty(TrackTitle) ? "" : (" • " + TrackTitle);
                return Ip + ":" + Port + " • " + Platform + " (" + dac + ")" + now;
            }
        }

        public string StatusBadge
        {
            get
            {
                if (IsConnected) return "CONECTADO";
                if (IsPaired) return "EMPAREJADO";
                return "DISPONIBLE";
            }
        }
    }

    public sealed class QueueEntry
    {
        public int Index { get; set; }
        public string TrackId { get; set; }
        public string Title { get; set; }
        public string Artist { get; set; }
        public string Album { get; set; }
        public string Quality { get; set; }
        public long DurationMs { get; set; }
        public bool IsCurrent { get; set; }

        public QueueEntry()
        {
            TrackId = string.Empty;
            Title = string.Empty;
            Artist = string.Empty;
            Album = string.Empty;
            Quality = "PCM";
        }

        public string DisplayDuration
        {
            get { return TrackItem.FormatMs(DurationMs); }
        }

        public string PrefixMark
        {
            get { return IsCurrent ? "▶" : (Index + 1).ToString(); }
        }
    }

    public sealed class LyricLine : INotifyPropertyChanged
    {
        private bool _isActive;

        public long TimeMs { get; set; }
        public string Text { get; set; }

        public LyricLine()
        {
            Text = string.Empty;
        }

        public bool IsActive
        {
            get { return _isActive; }
            set
            {
                if (_isActive != value)
                {
                    _isActive = value;
                    PropertyChangedEventHandler h = PropertyChanged;
                    if (h != null) h(this, new PropertyChangedEventArgs("IsActive"));
                    if (h != null) h(this, new PropertyChangedEventArgs("OpacityValue"));
                }
            }
        }

        public double OpacityValue
        {
            get { return _isActive ? 1.0 : 0.42; }
        }

        public event PropertyChangedEventHandler PropertyChanged;
    }

    public sealed class PlaybackSnapshot
    {
        public bool IsPlaying { get; set; }
        public bool IsActive { get; set; }
        public string TrackId { get; set; }
        public string Title { get; set; }
        public string Artist { get; set; }
        public string Album { get; set; }
        public long PositionMs { get; set; }
        public long DurationMs { get; set; }
        public int VolumePercent { get; set; }
        public bool Muted { get; set; }
        public string ShuffleMode { get; set; }
        public string RepeatMode { get; set; }
        public string QualityLabel { get; set; }
        public string TransportLabel { get; set; }
        public string DacName { get; set; }
        public string ArtworkUrl { get; set; }
        public bool IsRemoteControl { get; set; }
        public string SourceBadge { get; set; }
        public string DspBadge { get; set; }
        public string OutBadge { get; set; }
        public List<QueueEntry> Queue { get; set; }
        public List<LyricLine> Lyrics { get; set; }
        public bool LyricsSynced { get; set; }

        public PlaybackSnapshot()
        {
            TrackId = string.Empty;
            Title = "Not Playing";
            Artist = string.Empty;
            Album = string.Empty;
            VolumePercent = 100;
            ShuffleMode = "OFF";
            RepeatMode = "OFF";
            QualityLabel = string.Empty;
            TransportLabel = "Xbox Audio";
            DacName = "Xbox Console Audio";
            ArtworkUrl = string.Empty;
            SourceBadge = "IDLE";
            DspBadge = "DIRECT";
            OutBadge = "XBOX";
            Queue = new List<QueueEntry>();
            Lyrics = new List<LyricLine>();
        }
    }

    public sealed class PlaylistEntry
    {
        public string Id { get; set; }
        public string Name { get; set; }
        public List<string> TrackIds { get; set; }

        public PlaylistEntry()
        {
            Id = string.Empty;
            Name = "Playlist";
            TrackIds = new List<string>();
        }
    }

    public sealed class BrowseCardItem
    {
        public string Kind { get; set; }
        public string Key { get; set; }
        public string Title { get; set; }
        public string Subtitle { get; set; }
        public string CountLabel { get; set; }
        public string TierLabel { get; set; }
        public string ArtworkUrl { get; set; }
        public List<TrackItem> Tracks { get; set; }

        public BrowseCardItem()
        {
            Kind = "ALBUM";
            Key = string.Empty;
            Title = string.Empty;
            Subtitle = string.Empty;
            CountLabel = string.Empty;
            TierLabel = "SQ";
            ArtworkUrl = string.Empty;
            Tracks = new List<TrackItem>();
        }

        public ImageSource ArtworkImage
        {
            get
            {
                if (string.IsNullOrEmpty(ArtworkUrl)) return null;
                try { return new BitmapImage(new Uri(ArtworkUrl)); }
                catch { return null; }
            }
        }
    }

    public sealed class EqBandItem : INotifyPropertyChanged
    {
        private double _gainDb;

        public int Index { get; set; }
        public string FreqLabel { get; set; }

        public EqBandItem()
        {
            FreqLabel = "1kHz";
        }

        public double GainDb
        {
            get { return _gainDb; }
            set
            {
                double clamped = Math.Max(-12.0, Math.Min(12.0, Math.Round(value * 2.0) / 2.0));
                if (Math.Abs(_gainDb - clamped) > 0.01)
                {
                    _gainDb = clamped;
                    PropertyChangedEventHandler h = PropertyChanged;
                    if (h != null)
                    {
                        h(this, new PropertyChangedEventArgs("GainDb"));
                        h(this, new PropertyChangedEventArgs("DisplayGain"));
                    }
                }
            }
        }

        public string DisplayGain
        {
            get
            {
                if (_gainDb > 0.05) return "+" + _gainDb.ToString("0.0") + " dB";
                return _gainDb.ToString("0.0") + " dB";
            }
        }

        public event PropertyChangedEventHandler PropertyChanged;
    }
}
