using System;
using System.Collections.Generic;
using System.IO;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using KAIROPlayer.Xbox.Models;
using Windows.Data.Json;
using Windows.Networking;
using Windows.Networking.Connectivity;
using Windows.Networking.Sockets;
using Windows.Storage.Streams;

namespace KAIROPlayer.Xbox.Services
{
    public sealed class ProbeResult
    {
        public bool Reachable { get; set; }
        public bool RequiresPairing { get; set; }
        public PeerDevice Peer { get; set; }
        public string Error { get; set; }

        public ProbeResult()
        {
            Error = string.Empty;
        }
    }

    public sealed class PairResult
    {
        public bool Success { get; set; }
        public string Token { get; set; }
        public string DeviceId { get; set; }
        public string DeviceName { get; set; }
        public string Error { get; set; }

        public PairResult()
        {
            Token = string.Empty;
            DeviceId = string.Empty;
            DeviceName = string.Empty;
            Error = string.Empty;
        }
    }

    public sealed class KairoConnectService
    {
        public const int DiscoveryPort = 47820;
        public const int HttpPort = 47821;

        private readonly LocalLibraryService _library;
        private readonly AudioEngineService _engine;
        private readonly HttpClient _http;
        private readonly Dictionary<string, PeerDevice> _peers = new Dictionary<string, PeerDevice>();
        private readonly object _peersLock = new object();

        private DatagramSocket _udpSocket;
        private StreamSocketListener _httpListener;
        private CancellationTokenSource _cts;
        private bool _started;

        public event Action PeersUpdated;
        public event Action<TrackItem> IncomingHandoffRequested;

        public KairoConnectService(LocalLibraryService library, AudioEngineService engine)
        {
            _library = library;
            _engine = engine;
            _http = new HttpClient();
            _http.Timeout = TimeSpan.FromSeconds(5);
        }

        public async Task StartAsync()
        {
            if (_started) return;
            _started = true;
            _cts = new CancellationTokenSource();

            await StartUdpAsync();
            await StartHttpServerAsync();

            Task unused = RunBroadcastLoopAsync(_cts.Token);
        }

        public void Stop()
        {
            _started = false;
            if (_cts != null)
            {
                try { _cts.Cancel(); } catch { }
            }
            if (_udpSocket != null)
            {
                try { _udpSocket.Dispose(); } catch { }
                _udpSocket = null;
            }
            if (_httpListener != null)
            {
                try { _httpListener.Dispose(); } catch { }
                _httpListener = null;
            }
        }

        private async Task StartUdpAsync()
        {
            try
            {
                _udpSocket = new DatagramSocket();
                _udpSocket.MessageReceived += OnUdpMessageReceived;
                await _udpSocket.BindServiceNameAsync(DiscoveryPort.ToString());
            }
            catch
            {
                // Port 47820 might already be bound when testing on same PC; fall back to ephemeral send-only socket
                try
                {
                    if (_udpSocket != null) _udpSocket.Dispose();
                    _udpSocket = new DatagramSocket();
                    await _udpSocket.BindServiceNameAsync("");
                }
                catch
                {
                    _udpSocket = null;
                }
            }
        }

        private async Task StartHttpServerAsync()
        {
            try
            {
                _httpListener = new StreamSocketListener();
                _httpListener.ConnectionReceived += OnHttpConnectionReceived;
                await _httpListener.BindServiceNameAsync(HttpPort.ToString());
            }
            catch
            {
                // Port 47821 might be occupied on desktop test PC; client mode still works
                if (_httpListener != null)
                {
                    try { _httpListener.Dispose(); } catch { }
                    _httpListener = null;
                }
            }
        }

        private async Task RunBroadcastLoopAsync(CancellationToken token)
        {
            while (!token.IsCancellationRequested)
            {
                try
                {
                    if (_udpSocket != null)
                    {
                        PlaybackSnapshot snap = _engine.GetSnapshot();
                        JsonObject beacon = new JsonObject();
                        beacon["magic"] = JsonValue.CreateStringValue("HIFI_CONNECT_V1");
                        beacon["deviceId"] = JsonValue.CreateStringValue(_library.DeviceId);
                        beacon["deviceName"] = JsonValue.CreateStringValue("Xbox (KAIRO Player)");
                        beacon["platform"] = JsonValue.CreateStringValue("XBOX");
                        beacon["port"] = JsonValue.CreateNumberValue(HttpPort);
                        beacon["dacName"] = JsonValue.CreateStringValue(snap.DacName);
                        beacon["isPlaying"] = JsonValue.CreateBooleanValue(snap.IsPlaying);
                        beacon["trackTitle"] = JsonValue.CreateStringValue(snap.Title == "Not Playing" ? "" : snap.Title);
                        beacon["trackArtist"] = JsonValue.CreateStringValue(snap.Artist ?? "");

                        using (IOutputStream outStream = await _udpSocket.GetOutputStreamAsync(new HostName("255.255.255.255"), DiscoveryPort.ToString()))
                        using (DataWriter writer = new DataWriter(outStream))
                        {
                            writer.UnicodeEncoding = Windows.Storage.Streams.UnicodeEncoding.Utf8;
                            writer.WriteString(beacon.Stringify());
                            await writer.StoreAsync();
                            await writer.FlushAsync();
                        }
                    }

                    bool expired = false;
                    DateTime cutoff = DateTime.UtcNow.AddSeconds(-14);
                    lock (_peersLock)
                    {
                        List<string> toRemove = new List<string>();
                        foreach (KeyValuePair<string, PeerDevice> kv in _peers)
                        {
                            if (kv.Value.LastSeenUtc < cutoff) toRemove.Add(kv.Key);
                        }
                        for (int i = 0; i < toRemove.Count; i++)
                        {
                            _peers.Remove(toRemove[i]);
                            expired = true;
                        }
                    }
                    if (expired) RaisePeersUpdated();
                }
                catch
                {
                    // Ignore transient broadcast errors
                }

                try
                {
                    await Task.Delay(2000, token);
                }
                catch
                {
                    break;
                }
            }
        }

        private void OnUdpMessageReceived(DatagramSocket sender, DatagramSocketMessageReceivedEventArgs args)
        {
            try
            {
                DataReader reader = args.GetDataReader();
                reader.UnicodeEncoding = Windows.Storage.Streams.UnicodeEncoding.Utf8;
                uint len = reader.UnconsumedBufferLength;
                if (len == 0 || len > 8192) return;

                string payload = reader.ReadString(len);
                JsonObject obj;
                if (!JsonObject.TryParse(payload, out obj)) return;
                if (GetStr(obj, "magic") != "HIFI_CONNECT_V1") return;

                string devId = GetStr(obj, "deviceId");
                if (string.IsNullOrEmpty(devId) || devId == _library.DeviceId) return;

                string remoteIp = args.RemoteAddress != null ? args.RemoteAddress.CanonicalName : "";
                if (string.IsNullOrEmpty(remoteIp)) return;

                Dictionary<string, string> tokens = _library.LoadPeerTokens();
                PeerDevice p = new PeerDevice();
                p.DeviceId = devId;
                p.DeviceName = GetStr(obj, "deviceName", "Dispositivo KAIRO");
                p.Platform = GetStr(obj, "platform", "PC");
                p.Ip = remoteIp;
                p.Port = GetInt(obj, "port", HttpPort);
                p.DacName = GetStr(obj, "dacName", p.Platform);
                p.IsPlaying = GetBool(obj, "isPlaying", false);
                p.TrackTitle = GetStr(obj, "trackTitle", "");
                p.TrackArtist = GetStr(obj, "trackArtist", "");
                p.LastSeenUtc = DateTime.UtcNow;
                p.IsPaired = tokens.ContainsKey(devId);

                lock (_peersLock)
                {
                    PeerDevice existing;
                    if (_peers.TryGetValue(devId, out existing))
                    {
                        p.IsConnected = existing.IsConnected;
                    }
                    _peers[devId] = p;
                }
                RaisePeersUpdated();
            }
            catch
            {
                // Ignore malformed UDP packets
            }
        }

        public List<PeerDevice> GetPeersSnapshot()
        {
            Dictionary<string, string> tokens = _library.LoadPeerTokens();
            List<PeerDevice> list = new List<PeerDevice>();
            lock (_peersLock)
            {
                foreach (PeerDevice p in _peers.Values)
                {
                    p.IsPaired = tokens.ContainsKey(p.DeviceId);
                    list.Add(p);
                }
            }
            list.Sort((a, b) => string.Compare(a.DeviceName, b.DeviceName, StringComparison.OrdinalIgnoreCase));
            return list;
        }

        public async Task<ProbeResult> ProbePeerAsync(string ip, int port)
        {
            ProbeResult res = new ProbeResult();
            if (string.IsNullOrWhiteSpace(ip))
            {
                res.Error = "IP vacía";
                return res;
            }
            if (port <= 0) port = HttpPort;

            try
            {
                string url = "http://" + ip.Trim() + ":" + port + "/api/state";
                using (HttpRequestMessage req = new HttpRequestMessage(HttpMethod.Get, url))
                {
                    HttpResponseMessage resp = await _http.SendAsync(req);
                    if (!resp.IsSuccessStatusCode)
                    {
                        res.Error = "HTTP " + (int)resp.StatusCode;
                        return res;
                    }
                    string json = await resp.Content.ReadAsStringAsync();
                    JsonObject obj;
                    if (!JsonObject.TryParse(json, out obj))
                    {
                        res.Error = "Respuesta inválida";
                        return res;
                    }

                    string devId = GetStr(obj, "deviceId");
                    if (string.IsNullOrEmpty(devId)) devId = "peer_" + ip.Trim();

                    Dictionary<string, string> tokens = _library.LoadPeerTokens();
                    string savedTok;
                    tokens.TryGetValue(devId, out savedTok);

                    bool requiresPairing = GetBool(obj, "requiresPairing", false);
                    if (!string.IsNullOrEmpty(savedTok))
                    {
                        // Verify saved token works on protected endpoint
                        using (HttpRequestMessage checkReq = new HttpRequestMessage(HttpMethod.Get, "http://" + ip.Trim() + ":" + port + "/api/state?token=" + Uri.EscapeDataString(savedTok)))
                        {
                            checkReq.Headers.TryAddWithoutValidation("X-HiFi-Token", savedTok);
                            HttpResponseMessage checkResp = await _http.SendAsync(checkReq);
                            if (checkResp.IsSuccessStatusCode)
                            {
                                string checkJson = await checkResp.Content.ReadAsStringAsync();
                                JsonObject checkObj;
                                if (JsonObject.TryParse(checkJson, out checkObj))
                                {
                                    requiresPairing = GetBool(checkObj, "requiresPairing", false);
                                }
                            }
                        }
                    }

                    PeerDevice p = new PeerDevice();
                    p.DeviceId = devId;
                    p.DeviceName = GetStr(obj, "deviceName", ip.Trim());
                    p.Platform = GetStr(obj, "platform", "PC");
                    p.Ip = ip.Trim();
                    p.Port = port;
                    p.DacName = GetStr(obj, "dacName", p.Platform);
                    p.IsPlaying = GetBool(obj, "isPlaying", false);
                    p.TrackTitle = GetStr(obj, "title", "");
                    if (p.TrackTitle == "Not Playing") p.TrackTitle = "";
                    p.TrackArtist = GetStr(obj, "artist", "");
                    p.LastSeenUtc = DateTime.UtcNow;
                    p.IsPaired = !requiresPairing || !string.IsNullOrEmpty(savedTok);

                    lock (_peersLock)
                    {
                        _peers[devId] = p;
                    }
                    RaisePeersUpdated();

                    res.Reachable = true;
                    res.RequiresPairing = requiresPairing;
                    res.Peer = p;
                    return res;
                }
            }
            catch (Exception ex)
            {
                res.Error = ex.Message;
                return res;
            }
        }

        public async Task<PairResult> PairPeerAsync(string ip, int port, string pin)
        {
            PairResult res = new PairResult();
            if (port <= 0) port = HttpPort;
            try
            {
                JsonObject body = new JsonObject();
                body["pin"] = JsonValue.CreateStringValue((pin ?? "").Trim());
                body["deviceId"] = JsonValue.CreateStringValue(_library.DeviceId);
                body["deviceName"] = JsonValue.CreateStringValue("Xbox (KAIRO Player)");

                string url = "http://" + ip.Trim() + ":" + port + "/api/connect/pair";
                using (StringContent content = new StringContent(body.Stringify(), Encoding.UTF8, "application/json"))
                {
                    HttpResponseMessage resp = await _http.PostAsync(url, content);
                    string json = await resp.Content.ReadAsStringAsync();
                    JsonObject obj;
                    if (JsonObject.TryParse(json, out obj))
                    {
                        bool ok = GetBool(obj, "ok", false);
                        if (ok)
                        {
                            res.Success = true;
                            res.Token = GetStr(obj, "token");
                            res.DeviceId = GetStr(obj, "deviceId");
                            res.DeviceName = GetStr(obj, "deviceName", ip.Trim());
                            if (!string.IsNullOrEmpty(res.DeviceId) && !string.IsNullOrEmpty(res.Token))
                            {
                                _library.SavePeerToken(res.DeviceId, res.Token);
                            }
                            return res;
                        }
                        res.Error = GetStr(obj, "error", "PIN incorrecto");
                        return res;
                    }
                    res.Error = "Error HTTP " + (int)resp.StatusCode;
                }
            }
            catch (Exception ex)
            {
                res.Error = ex.Message;
            }
            return res;
        }

        public async Task<List<TrackItem>> FetchRemoteLibraryAsync(PeerDevice peer)
        {
            List<TrackItem> list = new List<TrackItem>();
            if (peer == null) return list;

            string token = GetTokenForPeer(peer.DeviceId);
            string url = "http://" + peer.Ip + ":" + peer.Port + "/api/library";

            try
            {
                using (HttpRequestMessage req = new HttpRequestMessage(HttpMethod.Get, url))
                {
                    if (!string.IsNullOrEmpty(token)) req.Headers.TryAddWithoutValidation("X-HiFi-Token", token);
                    HttpResponseMessage resp = await _http.SendAsync(req);
                    if (!resp.IsSuccessStatusCode) return list;

                    string json = await resp.Content.ReadAsStringAsync();
                    JsonArray arr;
                    if (!JsonArray.TryParse(json, out arr)) return list;

                    for (int i = 0; i < arr.Count; i++)
                    {
                        JsonObject o = arr[i].GetObject();
                        TrackItem t = new TrackItem();
                        t.Id = GetStr(o, "id");
                        t.Title = GetStr(o, "title", "Sin título");
                        t.Artist = GetStr(o, "artist", "Desconocido");
                        t.Album = GetStr(o, "album", "Desconocido");
                        t.Genre = GetStr(o, "genre", "");
                        t.Extension = GetStr(o, "extension", "flac");
                        t.DurationMs = GetLong(o, "durationMs", 0);
                        t.SampleRateHz = GetInt(o, "sampleRateHz", 44100);
                        t.BitDepth = GetInt(o, "bitDepth", 16);
                        t.QualityBadge = GetStr(o, "qualityBadge", t.Extension.ToUpperInvariant());
                        t.QualityTier = GetStr(o, "qualityTier", t.IsHiRes ? "HR" : "SQ");
                        t.IsLocal = false;
                        t.RemotePeerIp = peer.Ip;
                        t.RemotePeerPort = peer.Port;
                        t.RemoteToken = token;
                        string art = "http://" + peer.Ip + ":" + peer.Port + "/api/track-art?id=" + Uri.EscapeDataString(t.Id);
                        if (!string.IsNullOrEmpty(token)) art += "&token=" + Uri.EscapeDataString(token);
                        t.ArtworkUrl = art;
                        list.Add(t);
                    }
                }
            }
            catch
            {
                // Return partial/empty on transient error
            }
            return list;
        }

        public async Task<PlaybackSnapshot> FetchRemoteStateAsync(PeerDevice peer)
        {
            if (peer == null) return null;
            string token = GetTokenForPeer(peer.DeviceId);
            string url = "http://" + peer.Ip + ":" + peer.Port + "/api/state";
            try
            {
                using (HttpRequestMessage req = new HttpRequestMessage(HttpMethod.Get, url))
                {
                    if (!string.IsNullOrEmpty(token)) req.Headers.TryAddWithoutValidation("X-HiFi-Token", token);
                    HttpResponseMessage resp = await _http.SendAsync(req);
                    if (!resp.IsSuccessStatusCode) return null;

                    string json = await resp.Content.ReadAsStringAsync();
                    JsonObject obj;
                    if (!JsonObject.TryParse(json, out obj)) return null;

                    PlaybackSnapshot snap = new PlaybackSnapshot();
                    snap.IsRemoteControl = true;
                    snap.IsPlaying = GetBool(obj, "isPlaying", false);
                    snap.IsActive = GetBool(obj, "isActive", false);
                    snap.TrackId = GetStr(obj, "trackId");
                    snap.Title = GetStr(obj, "title", "Not Playing");
                    snap.Artist = GetStr(obj, "artist");
                    snap.Album = GetStr(obj, "album");
                    snap.PositionMs = GetLong(obj, "positionMs", 0);
                    snap.DurationMs = GetLong(obj, "durationMs", 0);
                    snap.VolumePercent = GetInt(obj, "volumePercent", 100);
                    snap.Muted = GetBool(obj, "muted", false);
                    snap.ShuffleMode = GetStr(obj, "shuffleMode", "OFF");
                    snap.RepeatMode = GetStr(obj, "repeatMode", "OFF");
                    snap.QualityLabel = GetStr(obj, "qualityLabel", "");
                    snap.TransportLabel = GetStr(obj, "transportLabel", peer.Platform);
                    snap.DacName = GetStr(obj, "dacName", peer.DeviceName);
                    snap.SourceBadge = string.IsNullOrEmpty(snap.QualityLabel) ? "IDLE" : snap.QualityLabel;
                    snap.DspBadge = "REMOTO";
                    snap.OutBadge = peer.Platform;

                    if (!string.IsNullOrEmpty(snap.TrackId))
                    {
                        string art = "http://" + peer.Ip + ":" + peer.Port + "/api/artwork?t=" + Uri.EscapeDataString(snap.TrackId);
                        if (!string.IsNullOrEmpty(token)) art += "&token=" + Uri.EscapeDataString(token);
                        snap.ArtworkUrl = art;
                    }

                    if (obj.ContainsKey("queue") && obj["queue"].ValueType == JsonValueType.Array)
                    {
                        JsonArray qArr = obj["queue"].GetArray();
                        for (int i = 0; i < qArr.Count; i++)
                        {
                            JsonObject qo = qArr[i].GetObject();
                            QueueEntry qe = new QueueEntry();
                            qe.Index = GetInt(qo, "index", i);
                            qe.TrackId = GetStr(qo, "trackId");
                            qe.Title = GetStr(qo, "title");
                            qe.Artist = GetStr(qo, "artist");
                            qe.Album = GetStr(qo, "album");
                            qe.Quality = GetStr(qo, "quality");
                            qe.DurationMs = GetLong(qo, "durationMs", 0);
                            qe.IsCurrent = GetBool(qo, "isCurrent", false);
                            snap.Queue.Add(qe);
                        }
                    }

                    snap.LyricsSynced = GetBool(obj, "lyricsSynced", false);
                    if (obj.ContainsKey("lyrics") && obj["lyrics"].ValueType == JsonValueType.Array)
                    {
                        JsonArray lArr = obj["lyrics"].GetArray();
                        for (int i = 0; i < lArr.Count; i++)
                        {
                            JsonObject lo = lArr[i].GetObject();
                            LyricLine ll = new LyricLine();
                            ll.TimeMs = GetLong(lo, "t", 0);
                            ll.Text = GetStr(lo, "text");
                            snap.Lyrics.Add(ll);
                        }
                    }

                    return snap;
                }
            }
            catch
            {
                return null;
            }
        }

        public async Task<bool> SendRemoteCommandAsync(PeerDevice peer, string action, JsonObject extraFields)
        {
            if (peer == null) return false;
            string token = GetTokenForPeer(peer.DeviceId);
            string url = "http://" + peer.Ip + ":" + peer.Port + "/api/command";

            JsonObject body = extraFields ?? new JsonObject();
            body["action"] = JsonValue.CreateStringValue(action);

            try
            {
                using (HttpRequestMessage req = new HttpRequestMessage(HttpMethod.Post, url))
                {
                    if (!string.IsNullOrEmpty(token)) req.Headers.TryAddWithoutValidation("X-HiFi-Token", token);
                    req.Content = new StringContent(body.Stringify(), Encoding.UTF8, "application/json");
                    HttpResponseMessage resp = await _http.SendAsync(req);
                    return resp.IsSuccessStatusCode;
                }
            }
            catch
            {
                return false;
            }
        }

        public async Task<bool> SyncCollectionsFromPeerAsync(PeerDevice peer)
        {
            if (peer == null) return false;
            string token = GetTokenForPeer(peer.DeviceId);
            string url = "http://" + peer.Ip + ":" + peer.Port + "/api/sync/collections";

            try
            {
                using (HttpRequestMessage req = new HttpRequestMessage(HttpMethod.Get, url))
                {
                    if (!string.IsNullOrEmpty(token)) req.Headers.TryAddWithoutValidation("X-HiFi-Token", token);
                    HttpResponseMessage resp = await _http.SendAsync(req);
                    if (!resp.IsSuccessStatusCode) return false;

                    string json = await resp.Content.ReadAsStringAsync();
                    JsonObject obj;
                    if (!JsonObject.TryParse(json, out obj)) return false;

                    if (obj.ContainsKey("favorites") && obj["favorites"].ValueType == JsonValueType.Array)
                    {
                        JsonArray favArr = obj["favorites"].GetArray();
                        List<string> ids = new List<string>();
                        for (int i = 0; i < favArr.Count; i++)
                        {
                            if (favArr[i].ValueType == JsonValueType.String) ids.Add(favArr[i].GetString());
                        }
                        _library.MergeFavorites(ids);
                    }

                    if (obj.ContainsKey("playlists") && obj["playlists"].ValueType == JsonValueType.Array)
                    {
                        JsonArray plArr = obj["playlists"].GetArray();
                        List<PlaylistEntry> pls = new List<PlaylistEntry>();
                        for (int i = 0; i < plArr.Count; i++)
                        {
                            if (plArr[i].ValueType != JsonValueType.Object) continue;
                            JsonObject po = plArr[i].GetObject();
                            PlaylistEntry pl = new PlaylistEntry();
                            pl.Id = GetStr(po, "id", Guid.NewGuid().ToString("N"));
                            pl.Name = GetStr(po, "name", "Playlist");
                            if (po.ContainsKey("trackIds") && po["trackIds"].ValueType == JsonValueType.Array)
                            {
                                JsonArray tids = po["trackIds"].GetArray();
                                for (int j = 0; j < tids.Count; j++)
                                {
                                    if (tids[j].ValueType == JsonValueType.String) pl.TrackIds.Add(tids[j].GetString());
                                }
                            }
                            pls.Add(pl);
                        }
                        _library.MergePlaylists(pls);
                    }
                    return true;
                }
            }
            catch
            {
                return false;
            }
        }

        public async Task<bool> SendRemoteEqAsync(PeerDevice peer, bool enabled, double preampDb, double[] gains, string presetName)
        {
            if (peer == null) return false;
            string token = GetTokenForPeer(peer.DeviceId);
            string url = "http://" + peer.Ip + ":" + peer.Port + "/api/eq";

            JsonObject body = new JsonObject();
            body["enabled"] = JsonValue.CreateBooleanValue(enabled);
            body["preampDb"] = JsonValue.CreateNumberValue(preampDb);
            body["presetName"] = JsonValue.CreateStringValue(presetName ?? "Custom");
            JsonArray arr = new JsonArray();
            if (gains != null)
            {
                for (int i = 0; i < gains.Length; i++)
                {
                    arr.Add(JsonValue.CreateNumberValue(gains[i]));
                }
            }
            body["gains"] = arr;

            try
            {
                using (HttpRequestMessage req = new HttpRequestMessage(HttpMethod.Post, url))
                {
                    if (!string.IsNullOrEmpty(token)) req.Headers.TryAddWithoutValidation("X-HiFi-Token", token);
                    req.Content = new StringContent(body.Stringify(), Encoding.UTF8, "application/json");
                    HttpResponseMessage resp = await _http.SendAsync(req);
                    return resp.IsSuccessStatusCode;
                }
            }
            catch
            {
                return false;
            }
        }

        public async Task<bool> SyncCollectionsFromPeerAsync(PeerDevice peer)
        {
            if (peer == null) return false;
            string token = GetTokenForPeer(peer.DeviceId);
            string url = "http://" + peer.Ip + ":" + peer.Port + "/api/sync/collections";

            try
            {
                using (HttpRequestMessage req = new HttpRequestMessage(HttpMethod.Get, url))
                {
                    if (!string.IsNullOrEmpty(token)) req.Headers.TryAddWithoutValidation("X-HiFi-Token", token);
                    HttpResponseMessage resp = await _http.SendAsync(req);
                    if (!resp.IsSuccessStatusCode) return false;

                    string json = await resp.Content.ReadAsStringAsync();
                    JsonObject obj;
                    if (!JsonObject.TryParse(json, out obj)) return false;

                    if (obj.ContainsKey("favorites") && obj["favorites"].ValueType == JsonValueType.Array)
                    {
                        JsonArray favArr = obj["favorites"].GetArray();
                        List<string> ids = new List<string>();
                        for (int i = 0; i < favArr.Count; i++)
                        {
                            if (favArr[i].ValueType == JsonValueType.String) ids.Add(favArr[i].GetString());
                        }
                        _library.MergeFavorites(ids);
                    }

                    if (obj.ContainsKey("playlists") && obj["playlists"].ValueType == JsonValueType.Array)
                    {
                        JsonArray plArr = obj["playlists"].GetArray();
                        List<PlaylistEntry> pls = new List<PlaylistEntry>();
                        for (int i = 0; i < plArr.Count; i++)
                        {
                            if (plArr[i].ValueType != JsonValueType.Object) continue;
                            JsonObject po = plArr[i].GetObject();
                            PlaylistEntry pl = new PlaylistEntry();
                            pl.Id = GetStr(po, "id", Guid.NewGuid().ToString("N"));
                            pl.Name = GetStr(po, "name", "Playlist");
                            if (po.ContainsKey("trackIds") && po["trackIds"].ValueType == JsonValueType.Array)
                            {
                                JsonArray tids = po["trackIds"].GetArray();
                                for (int j = 0; j < tids.Count; j++)
                                {
                                    if (tids[j].ValueType == JsonValueType.String) pl.TrackIds.Add(tids[j].GetString());
                                }
                            }
                            pls.Add(pl);
                        }
                        _library.MergePlaylists(pls);
                    }
                    return true;
                }
            }
            catch
            {
                return false;
            }
        }

        public string GetTokenForPeer(string deviceId)
        {
            if (string.IsNullOrEmpty(deviceId)) return string.Empty;
            Dictionary<string, string> tokens = _library.LoadPeerTokens();
            string tok;
            if (tokens.TryGetValue(deviceId, out tok)) return tok;
            return string.Empty;
        }

        public static string GetLocalIpv4Address()
        {
            try
            {
                IReadOnlyList<HostName> hosts = NetworkInformation.GetHostNames();
                for (int i = 0; i < hosts.Count; i++)
                {
                    HostName hn = hosts[i];
                    if (hn.Type == HostNameType.Ipv4 && hn.IPInformation != null && hn.IPInformation.NetworkAdapter != null)
                    {
                        string ip = hn.CanonicalName;
                        if (!string.IsNullOrEmpty(ip) && !ip.StartsWith("127.") && !ip.StartsWith("169.254."))
                        {
                            return ip;
                        }
                    }
                }
            }
            catch { }
            return "127.0.0.1";
        }

        // ── Incoming KAIRO Connect HTTP Server (for PC/Android -> Xbox) ──────
        private async void OnHttpConnectionReceived(StreamSocketListener sender, StreamSocketListenerConnectionReceivedEventArgs args)
        {
            using (StreamSocket socket = args.Socket)
            {
                try
                {
                    string remoteIp = socket.Information.RemoteAddress != null ? socket.Information.RemoteAddress.CanonicalName : "";
                    bool isLocal = remoteIp == "127.0.0.1" || remoteIp == "::1";

                    string rawRequest = await ReadHttpRequestAsync(socket);
                    if (string.IsNullOrEmpty(rawRequest)) return;

                    int hdrEnd = rawRequest.IndexOf("\r\n\r\n", StringComparison.Ordinal);
                    string headers = hdrEnd >= 0 ? rawRequest.Substring(0, hdrEnd) : rawRequest;
                    string body = hdrEnd >= 0 ? rawRequest.Substring(hdrEnd + 4) : "";

                    string[] lines = headers.Split(new[] { "\r\n" }, StringSplitOptions.None);
                    if (lines.Length == 0) return;

                    string[] reqParts = lines[0].Split(' ');
                    if (reqParts.Length < 2) return;

                    string method = reqParts[0].ToUpperInvariant();
                    string fullPath = reqParts[1];
                    int qIdx = fullPath.IndexOf('?');
                    string path = qIdx >= 0 ? fullPath.Substring(0, qIdx) : fullPath;
                    string queryStr = qIdx >= 0 ? fullPath.Substring(qIdx + 1) : "";

                    string token = ExtractHeader(lines, "X-HiFi-Token");
                    if (string.IsNullOrEmpty(token)) token = ExtractQueryParam(queryStr, "token");

                    if (method == "OPTIONS")
                    {
                        await SendHttpResponseAsync(socket, 200, "text/plain", "", "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\nAccess-Control-Allow-Headers: Content-Type, X-HiFi-Token\r\n");
                        return;
                    }

                    if (method == "POST" && path == "/api/connect/pair")
                    {
                        JsonObject p;
                        if (!JsonObject.TryParse(body, out p)) p = new JsonObject();
                        string pin = GetStr(p, "pin");
                        string devId = GetStr(p, "deviceId");
                        string devName = GetStr(p, "deviceName", "Dispositivo");

                        if (!string.IsNullOrEmpty(pin) && pin == _library.ConnectPin && !string.IsNullOrEmpty(devId))
                        {
                            Dictionary<string, string> trusted = _library.LoadTrustedIncomingTokens();
                            string tok;
                            if (!trusted.TryGetValue(devId, out tok) || string.IsNullOrEmpty(tok))
                            {
                                tok = GenerateRandomHexToken();
                                _library.SaveTrustedIncomingToken(devId, tok);
                            }
                            JsonObject okObj = new JsonObject();
                            okObj["ok"] = JsonValue.CreateBooleanValue(true);
                            okObj["token"] = JsonValue.CreateStringValue(tok);
                            okObj["deviceId"] = JsonValue.CreateStringValue(_library.DeviceId);
                            okObj["deviceName"] = JsonValue.CreateStringValue("Xbox (KAIRO Player)");
                            await SendHttpResponseAsync(socket, 200, "application/json; charset=utf-8", okObj.Stringify(), "");
                        }
                        else
                        {
                            await SendHttpResponseAsync(socket, 403, "application/json; charset=utf-8", "{\"ok\":false,\"error\":\"PIN incorrecto\"}", "");
                        }
                        return;
                    }

                    bool validToken = IsValidIncomingToken(token);
                    if (!isLocal && path != "/api/state" && !validToken)
                    {
                        await SendHttpResponseAsync(socket, 401, "application/json; charset=utf-8", "{\"ok\":false,\"error\":\"PAIRING_REQUIRED\"}", "");
                        return;
                    }

                    if (method == "GET" && path == "/api/state")
                    {
                        JsonObject st = BuildIncomingStateJson();
                        if (!isLocal) st["requiresPairing"] = JsonValue.CreateBooleanValue(!validToken);
                        await SendHttpResponseAsync(socket, 200, "application/json; charset=utf-8", st.Stringify(), "");
                    }
                    else if (method == "GET" && path == "/api/library")
                    {
                        JsonArray arr = new JsonArray();
                        List<TrackItem> tracks = _library.GetLocalTracksSnapshot();
                        for (int i = 0; i < tracks.Count; i++)
                        {
                            TrackItem t = tracks[i];
                            JsonObject o = new JsonObject();
                            o["id"] = JsonValue.CreateStringValue(t.Id);
                            o["title"] = JsonValue.CreateStringValue(t.Title);
                            o["artist"] = JsonValue.CreateStringValue(t.Artist);
                            o["album"] = JsonValue.CreateStringValue(t.Album);
                            o["extension"] = JsonValue.CreateStringValue(t.Extension);
                            o["durationMs"] = JsonValue.CreateNumberValue(t.DurationMs);
                            o["sampleRateHz"] = JsonValue.CreateNumberValue(t.SampleRateHz);
                            o["bitDepth"] = JsonValue.CreateNumberValue(t.BitDepth);
                            o["qualityBadge"] = JsonValue.CreateStringValue(t.QualityBadge);
                            o["qualityTier"] = JsonValue.CreateStringValue(t.QualityTier);
                            arr.Add(o);
                        }
                        await SendHttpResponseAsync(socket, 200, "application/json; charset=utf-8", arr.Stringify(), "");
                    }
                    else if (method == "POST" && path == "/api/command")
                    {
                        JsonObject cmd;
                        if (!JsonObject.TryParse(body, out cmd)) cmd = new JsonObject();
                        HandleIncomingCommand(cmd, remoteIp);
                        await SendHttpResponseAsync(socket, 200, "application/json; charset=utf-8", "{\"ok\":true}", "");
                    }
                    else
                    {
                        await SendHttpResponseAsync(socket, 404, "text/plain", "Not found", "");
                    }
                }
                catch
                {
                    // Ignore client disconnect
                }
            }
        }

        private void HandleIncomingCommand(JsonObject cmd, string remoteIp)
        {
            string act = GetStr(cmd, "action");
            if (act == "toggle") _engine.TogglePlayPause();
            else if (act == "play") _engine.SetPaused(false);
            else if (act == "pause") _engine.SetPaused(true);
            else if (act == "next") _engine.Next();
            else if (act == "prev") _engine.Previous();
            else if (act == "seek") _engine.SeekMilliseconds(GetLong(cmd, "positionMs", 0));
            else if (act == "setVolume") _engine.SetVolumePercent(GetInt(cmd, "percent", 100));
            else if (act == "stepVolume") _engine.StepVolume(GetInt(cmd, "delta", 0));
            else if (act == "toggleMute") _engine.ToggleMute();
            else if (act == "cycleShuffle") _engine.CycleShuffle();
            else if (act == "cycleRepeat") _engine.CycleRepeat();
            else if (act == "jumpQueue") _engine.JumpToQueueIndex(GetInt(cmd, "index", -1));
            else if (act == "playTrack")
            {
                TrackItem t = _library.FindLocalTrackById(GetStr(cmd, "trackId"));
                if (t != null) _engine.PlayTrack(t, _library.GetLocalTracksSnapshot(), 0);
            }
            else if (act == "addToQueue")
            {
                TrackItem t = _library.FindLocalTrackById(GetStr(cmd, "trackId"));
                if (t != null) _engine.AddToQueue(t);
            }
            else if (act == "handoffFrom")
            {
                string srcIp = GetStr(cmd, "sourceIp");
                if (string.IsNullOrEmpty(srcIp) || srcIp == "127.0.0.1" || srcIp == "0.0.0.0") srcIp = remoteIp;
                int srcPort = GetInt(cmd, "sourcePort", HttpPort);
                string tid = GetStr(cmd, "trackId");
                long posMs = GetLong(cmd, "positionMs", 0);
                if (!string.IsNullOrEmpty(srcIp) && !string.IsNullOrEmpty(tid))
                {
                    TrackItem handoffTrack = new TrackItem();
                    handoffTrack.Id = tid;
                    handoffTrack.Title = GetStr(cmd, "title", "LAN Handoff");
                    handoffTrack.Artist = GetStr(cmd, "artist", "");
                    handoffTrack.Album = GetStr(cmd, "album", "");
                    handoffTrack.IsLocal = false;
                    handoffTrack.RemotePeerIp = srcIp;
                    handoffTrack.RemotePeerPort = srcPort;
                    handoffTrack.QualityBadge = "STREAM";
                    handoffTrack.ArtworkUrl = "http://" + srcIp + ":" + srcPort + "/api/track-art?id=" + Uri.EscapeDataString(tid);

                    _engine.PlayTrack(handoffTrack, null, posMs);
                    Action<TrackItem> h = IncomingHandoffRequested;
                    if (h != null) h(handoffTrack);
                }
            }
        }

        private JsonObject BuildIncomingStateJson()
        {
            PlaybackSnapshot snap = _engine.GetSnapshot();
            JsonObject o = new JsonObject();
            o["deviceId"] = JsonValue.CreateStringValue(_library.DeviceId);
            o["deviceName"] = JsonValue.CreateStringValue("Xbox (KAIRO Player)");
            o["platform"] = JsonValue.CreateStringValue("XBOX");
            o["isPlaying"] = JsonValue.CreateBooleanValue(snap.IsPlaying);
            o["isActive"] = JsonValue.CreateBooleanValue(snap.IsActive);
            o["title"] = JsonValue.CreateStringValue(snap.Title);
            o["artist"] = JsonValue.CreateStringValue(snap.Artist);
            o["album"] = JsonValue.CreateStringValue(snap.Album);
            o["trackId"] = JsonValue.CreateStringValue(snap.TrackId);
            o["positionMs"] = JsonValue.CreateNumberValue(snap.PositionMs);
            o["durationMs"] = JsonValue.CreateNumberValue(snap.DurationMs);
            o["volumePercent"] = JsonValue.CreateNumberValue(snap.VolumePercent);
            o["muted"] = JsonValue.CreateBooleanValue(snap.Muted);
            o["shuffleMode"] = JsonValue.CreateStringValue(snap.ShuffleMode);
            o["repeatMode"] = JsonValue.CreateStringValue(snap.RepeatMode);
            o["qualityLabel"] = JsonValue.CreateStringValue(snap.QualityLabel);
            o["transportLabel"] = JsonValue.CreateStringValue(snap.TransportLabel);
            o["dacName"] = JsonValue.CreateStringValue(snap.DacName);

            JsonArray qArr = new JsonArray();
            for (int i = 0; i < snap.Queue.Count; i++)
            {
                QueueEntry qe = snap.Queue[i];
                JsonObject qo = new JsonObject();
                qo["index"] = JsonValue.CreateNumberValue(qe.Index);
                qo["trackId"] = JsonValue.CreateStringValue(qe.TrackId);
                qo["title"] = JsonValue.CreateStringValue(qe.Title);
                qo["artist"] = JsonValue.CreateStringValue(qe.Artist);
                qo["album"] = JsonValue.CreateStringValue(qe.Album);
                qo["quality"] = JsonValue.CreateStringValue(qe.Quality);
                qo["durationMs"] = JsonValue.CreateNumberValue(qe.DurationMs);
                qo["isCurrent"] = JsonValue.CreateBooleanValue(qe.IsCurrent);
                qArr.Add(qo);
            }
            o["queue"] = qArr;
            o["lyrics"] = new JsonArray();
            o["lyricsSynced"] = JsonValue.CreateBooleanValue(snap.LyricsSynced);
            return o;
        }

        private bool IsValidIncomingToken(string token)
        {
            if (string.IsNullOrEmpty(token)) return false;
            Dictionary<string, string> trusted = _library.LoadTrustedIncomingTokens();
            foreach (string v in trusted.Values)
            {
                if (v == token) return true;
            }
            return false;
        }

        private static string GenerateRandomHexToken()
        {
            byte[] buf = new byte[16];
            using (RandomNumberGenerator rng = RandomNumberGenerator.Create())
            {
                rng.GetBytes(buf);
            }
            StringBuilder sb = new StringBuilder(32);
            for (int i = 0; i < buf.Length; i++) sb.Append(buf[i].ToString("x2"));
            return sb.ToString();
        }

        private static async Task<string> ReadHttpRequestAsync(StreamSocket socket)
        {
            StringBuilder sb = new StringBuilder();
            using (DataReader reader = new DataReader(socket.InputStream))
            {
                reader.InputStreamOptions = InputStreamOptions.Partial;
                reader.UnicodeEncoding = Windows.Storage.Streams.UnicodeEncoding.Utf8;
                int contentLength = 0;
                int headerEnd = -1;

                for (int round = 0; round < 32; round++)
                {
                    uint loaded = await reader.LoadAsync(4096);
                    if (loaded == 0) break;
                    sb.Append(reader.ReadString(loaded));
                    string cur = sb.ToString();
                    if (headerEnd < 0)
                    {
                        headerEnd = cur.IndexOf("\r\n\r\n", StringComparison.Ordinal);
                        if (headerEnd >= 0)
                        {
                            string hdrs = cur.Substring(0, headerEnd);
                            string cl = ExtractHeader(hdrs.Split(new[] { "\r\n" }, StringSplitOptions.None), "Content-Length");
                            int.TryParse(cl, out contentLength);
                        }
                    }
                    if (headerEnd >= 0)
                    {
                        int bodyHave = Encoding.UTF8.GetByteCount(cur.Substring(headerEnd + 4));
                        if (bodyHave >= contentLength) break;
                    }
                }
                reader.DetachStream();
            }
            return sb.ToString();
        }

        private static async Task SendHttpResponseAsync(StreamSocket socket, int statusCode, string contentType, string body, string extraHeaders)
        {
            byte[] bodyBytes = Encoding.UTF8.GetBytes(body ?? "");
            string reason = statusCode == 200 ? "OK" : (statusCode == 401 ? "Unauthorized" : (statusCode == 403 ? "Forbidden" : "Not Found"));
            StringBuilder hdr = new StringBuilder();
            hdr.Append("HTTP/1.1 ").Append(statusCode).Append(' ').Append(reason).Append("\r\n");
            hdr.Append("Content-Type: ").Append(contentType).Append("\r\n");
            hdr.Append("Content-Length: ").Append(bodyBytes.Length).Append("\r\n");
            hdr.Append("Access-Control-Allow-Origin: *\r\n");
            hdr.Append("Cache-Control: no-cache\r\n");
            if (!string.IsNullOrEmpty(extraHeaders)) hdr.Append(extraHeaders);
            hdr.Append("Connection: close\r\n\r\n");

            using (DataWriter writer = new DataWriter(socket.OutputStream))
            {
                writer.UnicodeEncoding = Windows.Storage.Streams.UnicodeEncoding.Utf8;
                writer.WriteBytes(Encoding.UTF8.GetBytes(hdr.ToString()));
                if (bodyBytes.Length > 0) writer.WriteBytes(bodyBytes);
                await writer.StoreAsync();
                await writer.FlushAsync();
                writer.DetachStream();
            }
        }

        private static string ExtractHeader(string[] lines, string headerName)
        {
            string prefix = headerName + ":";
            for (int i = 0; i < lines.Length; i++)
            {
                if (lines[i].StartsWith(prefix, StringComparison.OrdinalIgnoreCase))
                {
                    return lines[i].Substring(prefix.Length).Trim();
                }
            }
            return string.Empty;
        }

        private static string ExtractQueryParam(string query, string key)
        {
            if (string.IsNullOrEmpty(query)) return string.Empty;
            string[] pairs = query.Split('&');
            for (int i = 0; i < pairs.Length; i++)
            {
                int eq = pairs[i].IndexOf('=');
                if (eq > 0)
                {
                    string k = Uri.UnescapeDataString(pairs[i].Substring(0, eq));
                    if (string.Equals(k, key, StringComparison.OrdinalIgnoreCase))
                    {
                        return Uri.UnescapeDataString(pairs[i].Substring(eq + 1));
                    }
                }
            }
            return string.Empty;
        }

        private void RaisePeersUpdated()
        {
            Action h = PeersUpdated;
            if (h != null) h();
        }

        private static string GetStr(JsonObject o, string key, string def = "")
        {
            IJsonValue v;
            if (o != null && o.TryGetValue(key, out v) && v.ValueType == JsonValueType.String)
            {
                return v.GetString();
            }
            return def;
        }

        private static int GetInt(JsonObject o, string key, int def = 0)
        {
            IJsonValue v;
            if (o != null && o.TryGetValue(key, out v) && v.ValueType == JsonValueType.Number)
            {
                return (int)v.GetNumber();
            }
            return def;
        }

        private static long GetLong(JsonObject o, string key, long def = 0)
        {
            IJsonValue v;
            if (o != null && o.TryGetValue(key, out v) && v.ValueType == JsonValueType.Number)
            {
                return (long)v.GetNumber();
            }
            return def;
        }

        private static bool GetBool(JsonObject o, string key, bool def = false)
        {
            IJsonValue v;
            if (o != null && o.TryGetValue(key, out v) && v.ValueType == JsonValueType.Boolean)
            {
                return v.GetBoolean();
            }
            return def;
        }
    }
}
