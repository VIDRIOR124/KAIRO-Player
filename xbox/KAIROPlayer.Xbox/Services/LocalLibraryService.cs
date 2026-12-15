using System;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using System.Threading.Tasks;
using KAIROPlayer.Xbox.Models;
using Windows.Data.Json;
using Windows.Storage;
using Windows.Storage.FileProperties;
using Windows.UI.Xaml.Media.Imaging;

namespace KAIROPlayer.Xbox.Services
{
    public sealed class LocalLibraryService
    {
        private static readonly HashSet<string> SupportedExtensions = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            ".flac", ".wav", ".mp3", ".m4a", ".aac", ".ogg", ".opus", ".wma"
        };

        private readonly List<TrackItem> _localTracks = new List<TrackItem>();
        private readonly object _lock = new object();

        public string DeviceId { get; private set; }
        public string ConnectPin { get; private set; }

        public LocalLibraryService()
        {
            LoadOrCreateIdentity();
        }

        private void LoadOrCreateIdentity()
        {
            ApplicationDataContainer settings = ApplicationData.Current.LocalSettings;
            object devObj;
            if (settings.Values.TryGetValue("DeviceId", out devObj) && devObj is string && !string.IsNullOrEmpty((string)devObj))
            {
                DeviceId = (string)devObj;
            }
            else
            {
                DeviceId = "kairo_xbox_" + Guid.NewGuid().ToString("N").Substring(0, 12);
                settings.Values["DeviceId"] = DeviceId;
            }

            object pinObj;
            if (settings.Values.TryGetValue("ConnectPin", out pinObj) && pinObj is string && ((string)pinObj).Length == 6)
            {
                ConnectPin = (string)pinObj;
            }
            else
            {
                Random rng = new Random();
                ConnectPin = rng.Next(100000, 999999).ToString();
                settings.Values["ConnectPin"] = ConnectPin;
            }
        }

        public string RegeneratePin()
        {
            Random rng = new Random();
            ConnectPin = rng.Next(100000, 999999).ToString();
            ApplicationData.Current.LocalSettings.Values["ConnectPin"] = ConnectPin;
            return ConnectPin;
        }

        public Dictionary<string, string> LoadPeerTokens()
        {
            Dictionary<string, string> map = new Dictionary<string, string>();
            object val;
            if (ApplicationData.Current.LocalSettings.Values.TryGetValue("PeerTokensJson", out val) && val is string)
            {
                JsonObject obj;
                if (JsonObject.TryParse((string)val, out obj))
                {
                    foreach (KeyValuePair<string, IJsonValue> kv in obj)
                    {
                        if (kv.Value.ValueType == JsonValueType.String)
                        {
                            map[kv.Key] = kv.Value.GetString();
                        }
                    }
                }
            }
            return map;
        }

        public void SavePeerToken(string deviceId, string token)
        {
            if (string.IsNullOrEmpty(deviceId) || string.IsNullOrEmpty(token)) return;
            Dictionary<string, string> map = LoadPeerTokens();
            map[deviceId] = token;
            JsonObject obj = new JsonObject();
            foreach (KeyValuePair<string, string> kv in map)
            {
                obj[kv.Key] = JsonValue.CreateStringValue(kv.Value);
            }
            ApplicationData.Current.LocalSettings.Values["PeerTokensJson"] = obj.Stringify();
        }

        public Dictionary<string, string> LoadTrustedIncomingTokens()
        {
            Dictionary<string, string> map = new Dictionary<string, string>();
            object val;
            if (ApplicationData.Current.LocalSettings.Values.TryGetValue("TrustedIncomingJson", out val) && val is string)
            {
                JsonObject obj;
                if (JsonObject.TryParse((string)val, out obj))
                {
                    foreach (KeyValuePair<string, IJsonValue> kv in obj)
                    {
                        if (kv.Value.ValueType == JsonValueType.String)
                        {
                            map[kv.Key] = kv.Value.GetString();
                        }
                    }
                }
            }
            return map;
        }

        public void SaveTrustedIncomingToken(string deviceId, string token)
        {
            if (string.IsNullOrEmpty(deviceId) || string.IsNullOrEmpty(token)) return;
            Dictionary<string, string> map = LoadTrustedIncomingTokens();
            map[deviceId] = token;
            JsonObject obj = new JsonObject();
            foreach (KeyValuePair<string, string> kv in map)
            {
                obj[kv.Key] = JsonValue.CreateStringValue(kv.Value);
            }
            ApplicationData.Current.LocalSettings.Values["TrustedIncomingJson"] = obj.Stringify();
        }

        public void SaveLastPeer(string ip, int port, string deviceId, string deviceName)
        {
            ApplicationDataContainer s = ApplicationData.Current.LocalSettings;
            s.Values["LastPeerIp"] = ip ?? "";
            s.Values["LastPeerPort"] = port;
            s.Values["LastPeerId"] = deviceId ?? "";
            s.Values["LastPeerName"] = deviceName ?? "";
        }

        public string GetLastPeerIp()
        {
            object v;
            if (ApplicationData.Current.LocalSettings.Values.TryGetValue("LastPeerIp", out v) && v is string)
            {
                return (string)v;
            }
            return string.Empty;
        }

        public List<TrackItem> GetLocalTracksSnapshot()
        {
            lock (_lock)
            {
                return new List<TrackItem>(_localTracks);
            }
        }

        public TrackItem FindLocalTrackById(string trackId)
        {
            if (string.IsNullOrEmpty(trackId)) return null;
            lock (_lock)
            {
                for (int i = 0; i < _localTracks.Count; i++)
                {
                    if (_localTracks[i].Id == trackId) return _localTracks[i];
                }
            }
            return null;
        }

        public async Task<List<TrackItem>> ScanAllLocalSourcesAsync()
        {
            List<TrackItem> found = new List<TrackItem>();

            try
            {
                StorageFolder removable = KnownFolders.RemovableDevices;
                IReadOnlyList<StorageFolder> drives = await removable.GetFoldersAsync();
                for (int i = 0; i < drives.Count; i++)
                {
                    await ScanFolderRecursiveAsync(drives[i], found, 0);
                }
            }
            catch
            {
                // Removable storage may be unavailable or denied on desktop without USB
            }

            try
            {
                StorageFolder musicLib = KnownFolders.MusicLibrary;
                await ScanFolderRecursiveAsync(musicLib, found, 0);
            }
            catch
            {
                // Music library may be empty or restricted
            }

            lock (_lock)
            {
                _localTracks.Clear();
                _localTracks.AddRange(found);
            }
            return found;
        }

        private async Task ScanFolderRecursiveAsync(StorageFolder folder, List<TrackItem> output, int depth)
        {
            if (depth > 8 || output.Count >= 2500) return;

            try
            {
                IReadOnlyList<StorageFile> files = await folder.GetFilesAsync();
                for (int i = 0; i < files.Count; i++)
                {
                    StorageFile file = files[i];
                    string ext = Path.GetExtension(file.Name) ?? "";
                    if (!SupportedExtensions.Contains(ext)) continue;

                    TrackItem item = await BuildTrackFromFileAsync(file, ext);
                    if (item != null) output.Add(item);
                }
            }
            catch
            {
                // Ignore protected folders
            }

            try
            {
                IReadOnlyList<StorageFolder> subFolders = await folder.GetFoldersAsync();
                for (int i = 0; i < subFolders.Count; i++)
                {
                    string name = subFolders[i].Name;
                    if (string.Equals(name, "System Volume Information", StringComparison.OrdinalIgnoreCase) ||
                        string.Equals(name, "$RECYCLE.BIN", StringComparison.OrdinalIgnoreCase))
                    {
                        continue;
                    }
                    await ScanFolderRecursiveAsync(subFolders[i], output, depth + 1);
                }
            }
            catch
            {
                // Ignore inaccessible subdirectories
            }
        }

        private async Task<TrackItem> BuildTrackFromFileAsync(StorageFile file, string ext)
        {
            string cleanExt = ext.TrimStart('.').ToLowerInvariant();
            string title = Path.GetFileNameWithoutExtension(file.Name);
            string artist = "Desconocido";
            string album = "USB / Local";
            string genre = "";
            long durationMs = 0;
            uint bitrate = 0;

            try
            {
                MusicProperties props = await file.Properties.GetMusicPropertiesAsync();
                if (!string.IsNullOrWhiteSpace(props.Title)) title = props.Title.Trim();
                if (!string.IsNullOrWhiteSpace(props.Artist)) artist = props.Artist.Trim();
                else if (!string.IsNullOrWhiteSpace(props.AlbumArtist)) artist = props.AlbumArtist.Trim();
                if (!string.IsNullOrWhiteSpace(props.Album)) album = props.Album.Trim();
                if (props.Genre != null && props.Genre.Count > 0) genre = props.Genre[0];
                durationMs = (long)props.Duration.TotalMilliseconds;
                bitrate = props.Bitrate;
            }
            catch
            {
                // Fall back to filename metadata
            }

            bool isLossless = cleanExt == "flac" || cleanExt == "wav";
            int estRate = isLossless && bitrate > 1500000 ? 96000 : 44100;
            int estBits = isLossless && bitrate > 1500000 ? 24 : 16;

            TrackItem t = new TrackItem();
            t.Id = ComputeStableId(file.Path + "|" + file.Name);
            t.Title = title;
            t.Artist = artist;
            t.Album = album;
            t.Genre = genre;
            t.Extension = cleanExt;
            t.DurationMs = durationMs;
            t.SampleRateHz = estRate;
            t.BitDepth = estBits;
            t.QualityBadge = cleanExt.ToUpperInvariant();
            t.QualityTier = (estBits > 16 || estRate > 48000) ? "HR" : "SQ";
            t.IsLocal = true;
            t.LocalFile = file;
            t.FilePath = file.Path;
            return t;
        }

        public async Task<BitmapImage> GetLocalTrackArtworkAsync(StorageFile file)
        {
            if (file == null) return null;
            try
            {
                using (StorageItemThumbnail thumb = await file.GetThumbnailAsync(ThumbnailMode.MusicView, 360))
                {
                    if (thumb != null && thumb.Size > 0)
                    {
                        BitmapImage bmp = new BitmapImage();
                        await bmp.SetSourceAsync(thumb);
                        return bmp;
                    }
                }
            }
            catch
            {
                // No embedded art
            }
            return null;
        }

        private static string ComputeStableId(string input)
        {
            using (SHA256 sha = SHA256.Create())
            {
                byte[] bytes = sha.ComputeHash(Encoding.UTF8.GetBytes(input ?? ""));
                StringBuilder sb = new StringBuilder(20);
                for (int i = 0; i < 10; i++)
                {
                    sb.Append(bytes[i].ToString("x2"));
                }
                return sb.ToString();
            }
        }
    }
}
