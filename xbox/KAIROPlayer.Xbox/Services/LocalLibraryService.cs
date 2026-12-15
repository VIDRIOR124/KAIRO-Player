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

        public HashSet<string> LoadFavorites()
        {
            HashSet<string> set = new HashSet<string>();
            object val;
            if (ApplicationData.Current.LocalSettings.Values.TryGetValue("FavoritesJson", out val) && val is string)
            {
                JsonArray arr;
                if (JsonArray.TryParse((string)val, out arr))
                {
                    for (int i = 0; i < arr.Count; i++)
                    {
                        if (arr[i].ValueType == JsonValueType.String)
                        {
                            set.Add(arr[i].GetString());
                        }
                    }
                }
            }
            return set;
        }

        public void SaveFavorites(HashSet<string> favs)
        {
            JsonArray arr = new JsonArray();
            if (favs != null)
            {
                foreach (string id in favs)
                {
                    if (!string.IsNullOrEmpty(id)) arr.Add(JsonValue.CreateStringValue(id));
                }
            }
            ApplicationData.Current.LocalSettings.Values["FavoritesJson"] = arr.Stringify();
        }

        public bool IsFavorite(string trackId)
        {
            if (string.IsNullOrEmpty(trackId)) return false;
            return LoadFavorites().Contains(trackId);
        }

        public bool ToggleFavorite(string trackId)
        {
            if (string.IsNullOrEmpty(trackId)) return false;
            HashSet<string> favs = LoadFavorites();
            bool added;
            if (favs.Contains(trackId))
            {
                favs.Remove(trackId);
                added = false;
            }
            else
            {
                favs.Add(trackId);
                added = true;
            }
            SaveFavorites(favs);
            return added;
        }

        public void MergeFavorites(IEnumerable<string> remoteIds)
        {
            if (remoteIds == null) return;
            HashSet<string> favs = LoadFavorites();
            foreach (string id in remoteIds)
            {
                if (!string.IsNullOrEmpty(id)) favs.Add(id);
            }
            SaveFavorites(favs);
        }

        public List<PlaylistEntry> LoadPlaylists()
        {
            List<PlaylistEntry> list = new List<PlaylistEntry>();
            object val;
            if (ApplicationData.Current.LocalSettings.Values.TryGetValue("PlaylistsJson", out val) && val is string)
            {
                JsonArray arr;
                if (JsonArray.TryParse((string)val, out arr))
                {
                    for (int i = 0; i < arr.Count; i++)
                    {
                        if (arr[i].ValueType != JsonValueType.Object) continue;
                        JsonObject o = arr[i].GetObject();
                        PlaylistEntry pl = new PlaylistEntry();
                        pl.Id = o.ContainsKey("id") && o["id"].ValueType == JsonValueType.String ? o["id"].GetString() : Guid.NewGuid().ToString("N");
                        pl.Name = o.ContainsKey("name") && o["name"].ValueType == JsonValueType.String ? o["name"].GetString() : "Playlist";
                        if (o.ContainsKey("trackIds") && o["trackIds"].ValueType == JsonValueType.Array)
                        {
                            JsonArray tids = o["trackIds"].GetArray();
                            for (int j = 0; j < tids.Count; j++)
                            {
                                if (tids[j].ValueType == JsonValueType.String) pl.TrackIds.Add(tids[j].GetString());
                            }
                        }
                        list.Add(pl);
                    }
                }
            }
            return list;
        }

        public void SavePlaylists(List<PlaylistEntry> playlists)
        {
            JsonArray arr = new JsonArray();
            if (playlists != null)
            {
                for (int i = 0; i < playlists.Count; i++)
                {
                    PlaylistEntry pl = playlists[i];
                    JsonObject o = new JsonObject();
                    o["id"] = JsonValue.CreateStringValue(pl.Id ?? "");
                    o["name"] = JsonValue.CreateStringValue(pl.Name ?? "Playlist");
                    JsonArray tids = new JsonArray();
                    for (int j = 0; j < pl.TrackIds.Count; j++)
                    {
                        tids.Add(JsonValue.CreateStringValue(pl.TrackIds[j]));
                    }
                    o["trackIds"] = tids;
                    arr.Add(o);
                }
            }
            ApplicationData.Current.LocalSettings.Values["PlaylistsJson"] = arr.Stringify();
        }

        public void MergePlaylists(List<PlaylistEntry> remote)
        {
            if (remote == null || remote.Count == 0) return;
            List<PlaylistEntry> existing = LoadPlaylists();
            Dictionary<string, PlaylistEntry> byId = new Dictionary<string, PlaylistEntry>();
            for (int i = 0; i < existing.Count; i++) byId[existing[i].Id] = existing[i];
            for (int i = 0; i < remote.Count; i++)
            {
                byId[remote[i].Id] = remote[i];
            }
            SavePlaylists(new List<PlaylistEntry>(byId.Values));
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
