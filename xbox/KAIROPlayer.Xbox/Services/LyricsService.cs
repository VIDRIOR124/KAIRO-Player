using System;
using System.Collections.Generic;
using System.Globalization;
using System.Net.Http;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using KAIROPlayer.Xbox.Models;
using Windows.Data.Json;

namespace KAIROPlayer.Xbox.Services
{
    public sealed class LyricsResult
    {
        public List<LyricLine> Lines { get; set; }
        public bool Synced { get; set; }
        public string Source { get; set; }

        public LyricsResult()
        {
            Lines = new List<LyricLine>();
            Source = string.Empty;
        }
    }

    public sealed class LyricsService
    {
        private static readonly Regex LrcTagRegex = new Regex(@"\[(\d{1,3}):(\d{2})(?:[\.:](\d{1,3}))?\]", RegexOptions.Compiled);
        private readonly HttpClient _http = new HttpClient();
        private readonly Dictionary<string, LyricsResult> _cache = new Dictionary<string, LyricsResult>();

        public LyricsService()
        {
            _http.Timeout = TimeSpan.FromSeconds(7);
            _http.DefaultRequestHeaders.TryAddWithoutValidation("User-Agent", "KAIRO-Player-Xbox/1.0 (https://github.com/VIDRIOR124/KAIRO-Player)");
        }

        public async Task<LyricsResult> GetLyricsAsync(string trackId, string title, string artist, string album, long durationMs)
        {
            if (string.IsNullOrWhiteSpace(title) || string.Equals(title, "Not Playing", StringComparison.OrdinalIgnoreCase))
            {
                return new LyricsResult();
            }

            string cacheKey = !string.IsNullOrEmpty(trackId) ? trackId : (artist + "|" + title);
            LyricsResult cached;
            if (_cache.TryGetValue(cacheKey, out cached))
            {
                return cached;
            }

            LyricsResult res = new LyricsResult();
            try
            {
                string cleanArtist = string.Equals(artist, "Desconocido", StringComparison.OrdinalIgnoreCase) ? "" : (artist ?? "");
                int durSec = (int)Math.Max(0, durationMs / 1000);

                string getUrl = "https://lrclib.net/api/get?track_name=" + Uri.EscapeDataString(title) +
                                "&artist_name=" + Uri.EscapeDataString(cleanArtist) +
                                "&album_name=" + Uri.EscapeDataString(album ?? "");
                if (durSec > 0)
                {
                    getUrl += "&duration=" + durSec;
                }

                HttpResponseMessage resp = await _http.GetAsync(getUrl);
                if (resp.IsSuccessStatusCode)
                {
                    string json = await resp.Content.ReadAsStringAsync();
                    JsonObject obj;
                    if (JsonObject.TryParse(json, out obj))
                    {
                        res = ParseLrcLibObject(obj);
                    }
                }

                if (res.Lines.Count == 0)
                {
                    string q = (cleanArtist + " " + title).Trim();
                    string searchUrl = "https://lrclib.net/api/search?q=" + Uri.EscapeDataString(q);
                    HttpResponseMessage sResp = await _http.GetAsync(searchUrl);
                    if (sResp.IsSuccessStatusCode)
                    {
                        string sJson = await sResp.Content.ReadAsStringAsync();
                        JsonArray arr;
                        if (JsonArray.TryParse(sJson, out arr) && arr.Count > 0)
                        {
                            for (int i = 0; i < arr.Count; i++)
                            {
                                JsonObject item = arr[i].GetObject();
                                LyricsResult candidate = ParseLrcLibObject(item);
                                if (candidate.Synced && candidate.Lines.Count > 0)
                                {
                                    res = candidate;
                                    break;
                                }
                                if (res.Lines.Count == 0 && candidate.Lines.Count > 0)
                                {
                                    res = candidate;
                                }
                            }
                        }
                    }
                }
            }
            catch
            {
                // Offline or LRCLIB unreachable
            }

            _cache[cacheKey] = res;
            return res;
        }

        public async Task<LyricsResult> SearchLyricsByQueryAsync(string query)
        {
            LyricsResult res = new LyricsResult();
            if (string.IsNullOrWhiteSpace(query)) return res;

            try
            {
                string searchUrl = "https://lrclib.net/api/search?q=" + Uri.EscapeDataString(query.Trim());
                HttpResponseMessage sResp = await _http.GetAsync(searchUrl);
                if (sResp.IsSuccessStatusCode)
                {
                    string sJson = await sResp.Content.ReadAsStringAsync();
                    JsonArray arr;
                    if (JsonArray.TryParse(sJson, out arr) && arr.Count > 0)
                    {
                        for (int i = 0; i < arr.Count; i++)
                        {
                            JsonObject item = arr[i].GetObject();
                            LyricsResult candidate = ParseLrcLibObject(item);
                            if (candidate.Synced && candidate.Lines.Count > 0)
                            {
                                return candidate;
                            }
                            if (res.Lines.Count == 0 && candidate.Lines.Count > 0)
                            {
                                res = candidate;
                            }
                        }
                    }
                }
            }
            catch
            {
                // LRCLIB unreachable
            }
            return res;
        }

        private static LyricsResult ParseLrcLibObject(JsonObject obj)
        {
            LyricsResult res = new LyricsResult();
            string synced = obj.ContainsKey("syncedLyrics") && obj["syncedLyrics"].ValueType == JsonValueType.String
                ? obj["syncedLyrics"].GetString()
                : "";
            string plain = obj.ContainsKey("plainLyrics") && obj["plainLyrics"].ValueType == JsonValueType.String
                ? obj["plainLyrics"].GetString()
                : "";

            if (!string.IsNullOrWhiteSpace(synced))
            {
                List<LyricLine> parsed = ParseLrc(synced);
                if (parsed.Count > 0)
                {
                    res.Lines = parsed;
                    res.Synced = true;
                    res.Source = "LRCLIB Synced";
                    return res;
                }
            }

            if (!string.IsNullOrWhiteSpace(plain))
            {
                string[] rawLines = plain.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries);
                for (int i = 0; i < rawLines.Length; i++)
                {
                    string ln = rawLines[i].Trim();
                    if (!string.IsNullOrEmpty(ln))
                    {
                        LyricLine line = new LyricLine();
                        line.TimeMs = i;
                        line.Text = ln;
                        res.Lines.Add(line);
                    }
                }
                res.Synced = false;
                res.Source = "LRCLIB Plain";
            }

            return res;
        }

        public static List<LyricLine> ParseLrc(string lrcText)
        {
            List<LyricLine> list = new List<LyricLine>();
            if (string.IsNullOrWhiteSpace(lrcText)) return list;

            string[] rows = lrcText.Split(new[] { '\r', '\n' }, StringSplitOptions.RemoveEmptyEntries);
            for (int r = 0; r < rows.Length; r++)
            {
                string row = rows[r].Trim();
                MatchCollection matches = LrcTagRegex.Matches(row);
                if (matches.Count == 0) continue;

                string text = LrcTagRegex.Replace(row, "").Trim();
                if (string.IsNullOrEmpty(text)) text = "♪";

                for (int m = 0; m < matches.Count; m++)
                {
                    Match match = matches[m];
                    long min = 0;
                    long sec = 0;
                    long ms = 0;
                    long.TryParse(match.Groups[1].Value, NumberStyles.Integer, CultureInfo.InvariantCulture, out min);
                    long.TryParse(match.Groups[2].Value, NumberStyles.Integer, CultureInfo.InvariantCulture, out sec);
                    if (match.Groups[3].Success)
                    {
                        string frac = match.Groups[3].Value;
                        long raw = 0;
                        long.TryParse(frac, NumberStyles.Integer, CultureInfo.InvariantCulture, out raw);
                        if (frac.Length == 1) ms = raw * 100;
                        else if (frac.Length == 2) ms = raw * 10;
                        else ms = raw;
                    }
                    LyricLine line = new LyricLine();
                    line.TimeMs = (min * 60 + sec) * 1000 + ms;
                    line.Text = text;
                    list.Add(line);
                }
            }

            list.Sort((a, b) => a.TimeMs.CompareTo(b.TimeMs));
            return list;
        }
    }
}
