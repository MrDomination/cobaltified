param([string]$RigFile = "$PSScriptRoot\cobalt_king_rig.json", [string]$Out, [string]$Tex = "$PSScriptRoot\..\src\main\resources\assets\cobaltified\textures")
# Paints the Cobalt King texture from cobalt_king_rig.json.
# 1) Builds the classic 64x32 Minecraft layout: blue King skin + Cobalt leggings, chestplate/boots and
#    the Cobalt Helmet, with a T-shaped visor and glowing eyes painted on the helmet's face.
# 2) Copies each segment's rows from that layout (and the cape's rows from cape.png) into its own
#    box-UV region, and paints the crown band and spikes.
# NOTE: PowerShell variable names ignore case, so names here are kept distinct on purpose.
Add-Type -AssemblyName System.Drawing
$spec = Get-Content $RigFile -Raw | ConvertFrom-Json
$TEXW = [int]$spec.texture[0]; $TEXH = [int]$spec.texture[1]
function C($hex) { [System.Drawing.Color]::FromArgb([Convert]::ToInt32("FF$hex", 16)) }
function Mix($a, $b, [double]$t) { [System.Drawing.Color]::FromArgb(255, [int]($a.R + ($b.R - $a.R) * $t), [int]($a.G + ($b.G - $a.G) * $t), [int]($a.B + ($b.B - $a.B) * $t)) }

# ---- 1. classic source layout ----
$classic = New-Object System.Drawing.Bitmap -ArgumentList 64, 32
function Layer($file, $x, $y, $w, $h, [switch]$Base) {
    $bmp = [System.Drawing.Bitmap]::FromFile($file)
    for ($j = 0; $j -lt $h; $j++) { for ($i = 0; $i -lt $w; $i++) {
        $p = $bmp.GetPixel($x + $i, $y + $j)
        if ($Base -or $p.A -ge 128) { $classic.SetPixel($x + $i, $y + $j, $p) }
    } }
    $bmp.Dispose()
}
# Base layer: no skin at all. Every area a skin would cover becomes riveted cobalt metal plating
# (the skin file is only used as a mask of which pixels the classic layout uses).
$mask = [System.Drawing.Bitmap]::FromFile("$Tex\entity\cobalt_king\skin_wide.png")
$metalRng = New-Object System.Random(81)
for ($y = 0; $y -lt 32; $y++) { for ($x = 0; $x -lt 64; $x++) {
    if ($mask.GetPixel($x, $y).A -eq 0) { continue }
    $lx = $x % 4; $ly = $y % 6
    $c = Mix (C '2F6BEA') (C '1A44B8') ([Math]::Min(1.0, $ly / 5.0))          # each plate lighter at the top
    if ($metalRng.Next(0, 100) -lt 12) { $c = Mix $c (C '0E2470') 0.35 }        # brushed-metal speckle
    if ($ly -eq 5) { $c = C '0B1A4F' }                                             # seam between plates
    if ($ly -eq 0) { $c = C '5A94FF' }                                             # plate edge highlight
    if ($ly -eq 2 -and $lx -eq 1 -and (($x + $y) % 8) -lt 4) { $c = C 'A8D2FF' }   # rivets
    $classic.SetPixel($x, $y, $c)
} }
$mask.Dispose()
Layer "$Tex\entity\equipment\humanoid_leggings\cobalt.png" 0 16 40 16
Layer "$Tex\entity\equipment\humanoid\cobalt.png" 0 0 32 16        # Cobalt Helmet
Layer "$Tex\entity\equipment\humanoid\cobalt.png" 0 16 56 16       # chestplate, sleeves, boots

# Helmet face (front of head = 8,8 .. 16,16): solid plate with a T-shaped opening + glowing eyes
$PLATE = C '2A62E8'; $PLATE_HI = C '5A94FF'; $PLATE_LO = C '163A9A'; $VOID = C '05070F'; $EYE = C '6FF6FF'
for ($j = 0; $j -lt 8; $j++) { for ($i = 0; $i -lt 8; $i++) {
    $c = Mix $PLATE_HI $PLATE ([Math]::Min(1.0, $j / 4.0))
    if ($i -eq 0 -or $i -eq 7 -or $j -eq 7) { $c = $PLATE_LO }
    $classic.SetPixel(8 + $i, 8 + $j, $c)
} }
for ($j = 0; $j -lt 3; $j++) { $classic.SetPixel(11, 8 + $j, $PLATE_HI); $classic.SetPixel(12, 8 + $j, $PLATE_HI) }  # centre ridge
for ($i = 1; $i -le 6; $i++) { $classic.SetPixel(8 + $i, 11, $VOID) }                                                    # eye slit
for ($j = 11; $j -le 14; $j++) { $classic.SetPixel(11, 8 + $j - 8, $VOID); $classic.SetPixel(12, 8 + $j - 8, $VOID) }   # vertical slit
$classic.SetPixel(10, 11, $EYE); $classic.SetPixel(13, 11, $EYE)                                                         # eyes in the slit

$cape = [System.Drawing.Bitmap]::FromFile("$Tex\entity\cobalt_king\cape.png")

# ---- 2. per-segment regions ----
$img = New-Object System.Drawing.Bitmap -ArgumentList $TEXW, $TEXH
function Put($x, $y, $col) { if ($x -ge 0 -and $y -ge 0 -and $x -lt $TEXW -and $y -lt $TEXH -and $col.A -gt 0) { $img.SetPixel($x, $y, $col) } }

foreach ($cb in $spec.cubes) {
    if ($cb.mirror_of) { continue }   # mirrored twins share their region
    $u = [int]$cb.uv[0]; $v = [int]$cb.uv[1]
    $cw = [int]$cb.size[0]; $chh = [int]$cb.size[1]; $cd = [int]$cb.size[2]
    if ($cb.src) {
        $so = $spec.src.($cb.src)[0]; $sd = $spec.src.($cb.src)[1]
        $su = [int]$so[0]; $sv = [int]$so[1]; $sdep = [int]$sd[2]
        $from = if ($cb.src -eq 'cape') { $cape } else { $classic }
        $r0 = [int]$cb.rows[0]; $r1 = [int]$cb.rows[1]
        for ($j = 0; $j -lt $cd; $j++) { for ($i = 0; $i -lt $cw; $i++) {        # top + bottom faces
            Put ($u + $cd + $i) ($v + $j) ($from.GetPixel($su + $sdep + $i, $sv + $j))
            Put ($u + $cd + $cw + $i) ($v + $j) ($from.GetPixel($su + $sdep + $cw + $i, $sv + $j))
        } }
        for ($r = $r0; $r -lt $r1; $r++) { for ($i = 0; $i -lt (2 * ($cw + $cd)); $i++) {   # side strip rows
            Put ($u + $i) ($v + $cd + $r - $r0) ($from.GetPixel($su + $i, $sv + $sdep + $r))
        } }
    } else {
        # crown pieces: band (sides only, open top) and spikes
        $strip = 2 * ($cw + $cd)
        switch ($cb.mat) {
            'crown_band' {
                for ($i = 0; $i -lt $strip; $i++) {
                    $m = $i % $cw
                    $gem = ($m -eq [int]($cw / 2) -or $m -eq [int]($cw / 2) - 1)
                    for ($r = 0; $r -lt $chh; $r++) {
                        $col = if ($r -eq 0) { C 'A8D2FF' } elseif ($r -eq $chh - 1 -and $chh -gt 2) { C '0E2470' } elseif ($gem) { C '3FE0FF' } elseif ($m -eq 0) { C '5A94FF' } else { C '2A62E8' }
                        Put ($u + $i) ($v + $cd + $r) $col
                    }
                }
            }
            'helm' {
                # great helm: riveted plate all round; the FRONT face is the dark inside, seen through the T-hole
                for ($j = 0; $j -lt $cd; $j++) { for ($i = 0; $i -lt (2 * $cw); $i++) {
                    Put ($u + $cd + $i) ($v + $j) $(if (($i % $cw) -eq [int]($cw / 2)) { C '6FA8FF' } else { C '2F6BEA' }) } }   # top with ridge
                for ($r = 0; $r -lt $chh; $r++) { for ($i = 0; $i -lt $strip; $i++) {
                    $col = Mix (C '4A86F5') (C '1A44B8') ($r / [Math]::Max(1, $chh - 1))
                    if ($r -eq $chh - 1) { $col = C '0E2470' }
                    if (($i % $cw) -eq 0 -or ($i % $cw) -eq $cw - 1) { $col = Mix $col (C '0E2470') 0.5 }
                    if ($r -eq 2 -and ($i % 3) -eq 1) { $col = C 'A8D2FF' }                                            # rivet line
                    Put ($u + $i) ($v + $cd + $r) $col
                } }
                for ($r = 0; $r -lt $chh; $r++) { for ($i = 0; $i -lt $cw; $i++) { Put ($u + $cd + $i) ($v + $cd + $r) (C '05070F') } }  # inside
                Put ($u + $cd + 2) ($v + $cd + 3) (C '6FF6FF'); Put ($u + $cd + 5) ($v + $cd + 3) (C '6FF6FF')                         # eyes
                Put ($u + $cd + 1) ($v + $cd + 3) (C '1C6F86'); Put ($u + $cd + 6) ($v + $cd + 3) (C '1C6F86')                         # eye glow
            }
            'faceplate' {
                for ($j = 0; $j -lt $cd; $j++) { for ($i = 0; $i -lt (2 * $cw); $i++) { Put ($u + $cd + $i) ($v + $j) (C '4A86F5') } }
                for ($r = 0; $r -lt $chh; $r++) { for ($i = 0; $i -lt $strip; $i++) {
                    $col = Mix (C '5A94FF') (C '2A62E8') ($r / [Math]::Max(1, $chh))
                    if ($r -eq $chh - 1 -and $chh -gt 1) { $col = C '1A44B8' }
                    Put ($u + $i) ($v + $cd + $r) $col
                } }
            }
            'cape' {
                # gradient continues across the three segments; inner face darker; emblem only on the middle one
                $topY = [double]$cb.to[1]
                for ($j = 0; $j -lt $cd; $j++) { for ($i = 0; $i -lt (2 * $cw); $i++) { Put ($u + $cd + $i) ($v + $j) (C '124A9C') } }
                for ($r = 0; $r -lt $chh; $r++) {
                    $t = [Math]::Min(1.0, [Math]::Max(0.0, (24 - ($topY - $r - 0.5)) / 16.0))
                    $capeCol = Mix (C '46D7FA') (C '1E6FD8') $t
                    for ($i = 0; $i -lt $strip; $i++) {
                        $col = $capeCol
                        if ($i -lt $cd -or ($i -ge $cd + $cw -and $i -lt 2 * $cd + $cw)) { $col = C '124A9C' }   # thin edges
                        elseif ($i -lt $cd + $cw) { $col = C '12407F' }                                            # inner side
                        else { $k = $i - (2 * $cd + $cw); if ($k -eq 0 -or $k -eq $cw - 1) { $col = C '124A9C' } }
                        Put ($u + $i) ($v + $cd + $r) $col
                    }
                }
                if ($cb.name -eq 'cape_low') { for ($k = 0; $k -lt $cw; $k++) { Put ($u + 2 * $cd + $cw + $k) ($v + $cd + $chh - 1) (C '8FF3FF') } }
                if ($cb.name -eq 'cape_mid') {
                    $emb = @("W..WW..W", "G.LLLL.G", "LLLLLLLL", "LGLLLLGL", ".LLLLLL.")   # 8 wide: centred exactly on the 10-wide cape
                    $ox = $u + 2 * $cd + $cw + [int](($cw - 8) / 2)
                    for ($r = 0; $r -lt $emb.Count; $r++) { for ($q = 0; $q -lt 8; $q++) {
                        $ch = $emb[$r][$q]
                        $ey = $v + $cd + 1 + $r   # one row down, clear of the hinge bar
                        if ($ch -eq 'W') { Put ($ox + $q) $ey (C 'FFFFFF') } elseif ($ch -eq 'L') { Put ($ox + $q) $ey (C 'E8FBFF') } elseif ($ch -eq 'G') { Put ($ox + $q) $ey (C '1A3FB0') }
                    } }
                }
            }
            'hinge' {
                # cape fold covers: same blue as the cape at that height, so they blend in instead of showing as lines
                $t = [Math]::Min(1.0, [Math]::Max(0.0, (24 - [double]$cb.from[1]) / 16.0))
                $fold = Mix (C '46D7FA') (C '1E6FD8') $t
                for ($j = 0; $j -lt $cd; $j++) { for ($i = 0; $i -lt (2 * $cw); $i++) { Put ($u + $cd + $i) ($v + $j) $fold } }
                for ($i = 0; $i -lt $strip; $i++) {
                    $k = $i - (2 * $cd + $cw)
                    $col = if ($i -lt $cd -or ($i -ge $cd + $cw -and $i -lt 2 * $cd + $cw) -or $k -eq 0 -or $k -eq $cw - 1) { C '124A9C' } else { $fold }
                    Put ($u + $i) ($v + $cd) $col
                }
            }
            'joint' {
                # mechanical joint ring: bright rim top and bottom, dark core with a cyan glow line
                for ($j = 0; $j -lt $cd; $j++) { for ($i = 0; $i -lt (2 * $cw); $i++) { Put ($u + $cd + $i) ($v + $j) (C '163A9A') } }
                $mid = [int](($chh - 1) / 2)
                for ($r = 0; $r -lt $chh; $r++) { for ($i = 0; $i -lt $strip; $i++) {
                    $col = if ($r -eq 0 -or $r -eq $chh - 1) { C '5A94FF' } elseif ($r -eq $mid) { C '3FE0FF' } else { C '0E2470' }
                    if (($r -eq 0 -or $r -eq $chh - 1) -and ($i % 4) -eq 1) { $col = C 'A8D2FF' }   # bolts
                    Put ($u + $i) ($v + $cd + $r) $col
                } }
            }
            'shoulder' {
                # shoulder plate: shaded cobalt plate with a cyan trim along the bottom edge
                for ($j = 0; $j -lt $cd; $j++) { for ($i = 0; $i -lt (2 * $cw); $i++) { Put ($u + $cd + $i) ($v + $j) $(if ($j -eq 0 -or $j -eq $cd - 1) { C '163A9A' } else { C '3E7BF2' }) } }
                for ($r = 0; $r -lt $chh; $r++) { for ($i = 0; $i -lt $strip; $i++) {
                    $col = if ($r -eq $chh - 1) { C 'A8D2FF' } elseif ($r -eq $chh - 2) { C '163A9A' } else { Mix (C '5A94FF') (C '2A62E8') ($r / [Math]::Max(1, $chh - 2)) }
                    Put ($u + $i) ($v + $cd + $r) $col
                } }
            }
            default {
                $tip = if ($cb.mat -eq 'spike_gem') { C '3FE0FF' } else { C 'C8F4FF' }
                for ($j = 0; $j -lt $cd; $j++) { for ($i = 0; $i -lt (2 * $cw); $i++) { Put ($u + $cd + $i) ($v + $j) $tip } }
                for ($r = 0; $r -lt $chh; $r++) { for ($i = 0; $i -lt $strip; $i++) {
                    $col = if ($r -eq 0 -and $cb.mat -eq 'spike_gem') { C '3FE0FF' } else { Mix (C '6FA8FF') (C '2A62E8') ($r / [Math]::Max(1, $chh - 1)) }
                    Put ($u + $i) ($v + $cd + $r) $col
                } }
            }
        }
    }
}
$img.Save($Out, [System.Drawing.Imaging.ImageFormat]::Png)
$img.Dispose(); $classic.Dispose(); $cape.Dispose()
"painted $($spec.cubes.Count) cubes -> $Out"
