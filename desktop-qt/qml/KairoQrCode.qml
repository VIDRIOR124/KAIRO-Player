import QtQuick

Canvas {
    id: root
    property string payload: ""
    property color foreground: "#0d0e11"
    property color background: "#f5f4f0"
    property int quietModules: 2

    onPayloadChanged: requestPaint()
    onForegroundChanged: requestPaint()
    onBackgroundChanged: requestPaint()

    function utf8Bytes(str) {
        var s = String(str || "")
        var out = []
        for (var i = 0; i < s.length; i++) {
            var c = s.charCodeAt(i)
            if (c < 0x80) out.push(c)
            else if (c < 0x800) { out.push(0xc0 | (c >> 6)); out.push(0x80 | (c & 0x3f)) }
            else { out.push(0xe0 | (c >> 12)); out.push(0x80 | ((c >> 6) & 0x3f)); out.push(0x80 | (c & 0x3f)) }
        }
        return out
    }

    function encodeQrMatrix(text) {
        var QR_SPEC = [
            null,
            { ver: 1, size: 21, dataCW: 19,  eccCW: 7,  blocks: 1, align: [] },
            { ver: 2, size: 25, dataCW: 34,  eccCW: 10, blocks: 1, align: [6, 18] },
            { ver: 3, size: 29, dataCW: 55,  eccCW: 15, blocks: 1, align: [6, 22] },
            { ver: 4, size: 33, dataCW: 80,  eccCW: 20, blocks: 1, align: [6, 26] },
            { ver: 5, size: 37, dataCW: 108, eccCW: 26, blocks: 1, align: [6, 30] },
            { ver: 6, size: 41, dataCW: 136, eccCW: 18, blocks: 2, align: [6, 34] }
        ]
        var GF_EXP = new Array(512)
        var GF_LOG = new Array(256)
        var x = 1
        for (var i = 0; i < 255; i++) {
            GF_EXP[i] = x; GF_LOG[x] = i
            x <<= 1
            if (x & 0x100) x ^= 0x11d
        }
        for (i = 255; i < 512; i++) GF_EXP[i] = GF_EXP[i - 255]
        var gfMul = function(a, b) { return (a === 0 || b === 0) ? 0 : GF_EXP[GF_LOG[a] + GF_LOG[b]] }

        var rsEncode = function(data, eccLen) {
            var poly = [1]
            for (var d = 0; d < eccLen; d++) {
                var next = new Array(poly.length + 1)
                for (var z = 0; z < next.length; z++) next[z] = 0
                var r = GF_EXP[d]
                for (var j = 0; j < poly.length; j++) {
                    next[j] ^= poly[j]
                    next[j + 1] ^= gfMul(poly[j], r)
                }
                poly = next
            }
            var res = new Array(eccLen)
            for (var k = 0; k < eccLen; k++) res[k] = 0
            for (var m = 0; m < data.length; m++) {
                var factor = data[m] ^ res[0]
                for (var s = 0; s < eccLen - 1; s++) res[s] = res[s + 1]
                res[eccLen - 1] = 0
                if (factor !== 0) {
                    for (var n = 0; n < eccLen; n++) res[n] ^= gfMul(poly[n + 1], factor)
                }
            }
            return res
        }

        var bchFormat = function(val) {
            var d = val << 10
            var g = 0x537
            for (var ii = 4; ii >= 0; ii--) {
                if (d & (1 << (ii + 10))) d ^= g << ii
            }
            return ((val << 10) | d) ^ 0x5412
        }

        var bytes = utf8Bytes(text)
        var spec = null
        for (var v = 1; v <= 6; v++) {
            if (bytes.length + 2 <= QR_SPEC[v].dataCW) { spec = QR_SPEC[v]; break }
        }
        if (!spec) return encodeQrMatrix(String(text).slice(0, 132))

        var bits = []
        var pushBits = function(val, n) { for (var b = n - 1; b >= 0; b--) bits.push((val >> b) & 1) }
        pushBits(4, 4)
        pushBits(bytes.length, 8)
        for (i = 0; i < bytes.length; i++) pushBits(bytes[i], 8)
        var maxBits = spec.dataCW * 8
        for (i = 0; i < 4 && bits.length < maxBits; i++) bits.push(0)
        while (bits.length % 8 !== 0) bits.push(0)

        var data = new Array(spec.dataCW)
        var numBytes = bits.length / 8
        for (i = 0; i < numBytes; i++) {
            var bv = 0
            for (var j2 = 0; j2 < 8; j2++) bv = (bv << 1) | bits[i * 8 + j2]
            data[i] = bv
        }
        var pads = [0xec, 0x11], pi = 0, idx = numBytes
        while (idx < spec.dataCW) data[idx++] = pads[pi++ & 1]

        var numBlocks = spec.blocks
        var bLen = spec.dataCW / numBlocks
        var dBlocks = [], eBlocks = []
        for (i = 0; i < numBlocks; i++) {
            var sl = data.slice(i * bLen, (i + 1) * bLen)
            dBlocks.push(sl)
            eBlocks.push(rsEncode(sl, spec.eccCW))
        }
        var codewords = []
        for (i = 0; i < bLen; i++) for (var bi = 0; bi < numBlocks; bi++) codewords.push(dBlocks[bi][i])
        for (i = 0; i < spec.eccCW; i++) for (var bj = 0; bj < numBlocks; bj++) codewords.push(eBlocks[bj][i])

        var N = spec.size
        var mat = new Array(N), rsv = new Array(N)
        for (var r = 0; r < N; r++) {
            mat[r] = new Array(N); rsv[r] = new Array(N)
            for (var c = 0; c < N; c++) { mat[r][c] = 0; rsv[r][c] = 0 }
        }
        var setMod = function(rr, cc, dark, lock) {
            if (rr < 0 || cc < 0 || rr >= N || cc >= N) return
            mat[rr][cc] = dark ? 2 : 1
            if (lock) rsv[rr][cc] = 1
        }
        var drawFinder = function(r0, c0) {
            for (var dr = -1; dr <= 7; dr++) {
                for (var dc = -1; dc <= 7; dc++) {
                    var inBox = dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6
                    var dark = inBox && (dr === 0 || dr === 6 || dc === 0 || dc === 6 || (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4))
                    setMod(r0 + dr, c0 + dc, dark, true)
                }
            }
        }
        drawFinder(0, 0); drawFinder(0, N - 7); drawFinder(N - 7, 0)
        for (i = 8; i < N - 8; i++) { setMod(6, i, (i & 1) === 0, true); setMod(i, 6, (i & 1) === 0, true) }
        for (var ai = 0; ai < spec.align.length; ai++) {
            for (var aj = 0; aj < spec.align.length; aj++) {
                var ar = spec.align[ai], ac = spec.align[aj]
                if ((ar === 6 && ac === 6) || (ar === 6 && ac === N - 7) || (ar === N - 7 && ac === 6)) continue
                for (var dr2 = -2; dr2 <= 2; dr2++) {
                    for (var dc2 = -2; dc2 <= 2; dc2++) {
                        setMod(ar + dr2, ac + dc2, Math.max(Math.abs(dr2), Math.abs(dc2)) !== 1, true)
                    }
                }
            }
        }
        for (i = 0; i < 9; i++) { rsv[8][i] = 1; rsv[i][8] = 1 }
        for (i = 0; i < 8; i++) { rsv[8][N - 1 - i] = 1; rsv[N - 1 - i][8] = 1 }
        setMod(N - 8, 8, true, true)

        var cwIdx = 0, bitIdx = 7
        var nextBit = function() {
            if (cwIdx >= codewords.length) return 0
            var b = (codewords[cwIdx] >> bitIdx) & 1
            if (--bitIdx < 0) { bitIdx = 7; cwIdx++ }
            return b
        }
        var dirUp = true
        for (var col = N - 1; col > 0; col -= 2) {
            if (col === 6) col--
            for (var step = 0; step < N; step++) {
                var row = dirUp ? (N - 1 - step) : step
                for (var kk = 0; kk < 2; kk++) {
                    var cc = col - kk
                    if (rsv[row][cc]) continue
                    var bit = nextBit() ^ (((row + cc) & 1) === 0 ? 1 : 0)
                    setMod(row, cc, bit === 1, false)
                }
            }
            dirUp = !dirUp
        }
        var fmt = bchFormat(8)
        var fmtPos1 = [[8,0],[8,1],[8,2],[8,3],[8,4],[8,5],[8,7],[8,8],[7,8],[5,8],[4,8],[3,8],[2,8],[1,8],[0,8]]
        var fmtPos2 = [[N-1,8],[N-2,8],[N-3,8],[N-4,8],[N-5,8],[N-6,8],[N-7,8],[8,N-8],[8,N-7],[8,N-6],[8,N-5],[8,N-4],[8,N-3],[8,N-2],[8,N-1]]
        for (i = 0; i < 15; i++) {
            var dk = ((fmt >> i) & 1) === 1
            setMod(fmtPos1[i][0], fmtPos1[i][1], dk, true)
            setMod(fmtPos2[i][0], fmtPos2[i][1], dk, true)
        }
        return { size: N, mat: mat }
    }

    onPaint: {
        var ctx = getContext("2d")
        ctx.reset()
        ctx.fillStyle = root.background.toString()
        ctx.fillRect(0, 0, width, height)
        if (!root.payload || root.payload.length === 0) return
        var qr = encodeQrMatrix(root.payload)
        var total = qr.size + root.quietModules * 2
        var cell = Math.min(width, height) / total
        var ox = (width - total * cell) * 0.5
        var oy = (height - total * cell) * 0.5
        ctx.fillStyle = root.foreground.toString()
        for (var r = 0; r < qr.size; r++) {
            for (var c = 0; c < qr.size; c++) {
                if (qr.mat[r][c] === 2) {
                    ctx.fillRect(ox + (c + root.quietModules) * cell, oy + (r + root.quietModules) * cell, Math.ceil(cell), Math.ceil(cell))
                }
            }
        }
    }
}
