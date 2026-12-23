# Draws the cAmSX3 on-screen controller skin (assets/controller_skins/camsx3) from nothing but shapes and
# the app's own typeface. Run it again after changing the look:
#   powershell -File make-camsx3-skin.ps1
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
$main = Join-Path $PSScriptRoot '..\app\src\main'
$out = Join-Path $main 'assets\controller_skins\camsx3'
New-Item -ItemType Directory -Force $out | Out-Null
$fonts = New-Object Drawing.Text.PrivateFontCollection
$fonts.AddFontFile((Resolve-Path (Join-Path $main 'res\font\russo_one.ttf')).Path)
$family = $fonts.Families[0]

function C($a, $hex) { [Drawing.Color]::FromArgb($a, [Convert]::ToInt32($hex.Substring(0, 2), 16), [Convert]::ToInt32($hex.Substring(2, 2), 16), [Convert]::ToInt32($hex.Substring(4, 2), 16)) }
$Red = 'ED1C24'; $Lean = 0.176

# Everything is drawn at twice the size and brought down, for clean edges on the slants.
function Draw-Image($name, $w, $h, $paint) {
    $big = New-Object Drawing.Bitmap ($w * 2), ($h * 2), ([Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [Drawing.Graphics]::FromImage($big); $g.SmoothingMode = 'AntiAlias'; $g.PixelOffsetMode = 'HighQuality'; $g.ScaleTransform(2, 2)
    & $paint $g $w $h
    $g.Dispose()
    $small = New-Object Drawing.Bitmap $w, $h, ([Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [Drawing.Graphics]::FromImage($small); $g.InterpolationMode = 'HighQualityBicubic'; $g.PixelOffsetMode = 'HighQuality'; $g.CompositingMode = 'SourceCopy'
    $g.DrawImage($big, (New-Object Drawing.Rectangle 0, 0, $w, $h)); $g.Dispose(); $big.Dispose()
    $small.Save((Join-Path $out "$name.png"), [Drawing.Imaging.ImageFormat]::Png); $small.Dispose()
}
function Get-Poly($pts) {
    $p = New-Object Drawing.Drawing2D.GraphicsPath
    $p.AddPolygon([Drawing.PointF[]]($pts | ForEach-Object { New-Object Drawing.PointF $_[0], $_[1] })); , $p
}
function Get-Disc($cx, $cy, $r) { $p = New-Object Drawing.Drawing2D.GraphicsPath; $p.AddEllipse([single]($cx - $r), [single]($cy - $r), [single](2 * $r), [single](2 * $r)); , $p }
function Fill-Fade($g, $path, $top, $bottom) {
    $b = $path.GetBounds(); $b.Inflate(1, 1)
    $br = New-Object Drawing.Drawing2D.LinearGradientBrush $b, $top, $bottom, 90.0
    $g.FillPath($br, $path); $br.Dispose()
}
function Stroke($g, $path, $color, $width) { $p = New-Object Drawing.Pen $color, $width; $p.LineJoin = 'Miter'; $g.DrawPath($p, $path); $p.Dispose() }

# The unlit lamps behind everything, and the lit ones where $glyph is.
function Draw-Lamps($g, $area, $glyph, $pitch, $unlit) {
    $b = $area.GetBounds(); $r = $pitch * 0.40
    $dim = New-Object Drawing.SolidBrush $unlit; $lit = New-Object Drawing.SolidBrush ([Drawing.Color]::White)
    $nx = [Math]::Ceiling($b.Width / $pitch / 2); $ny = [Math]::Ceiling($b.Height / $pitch / 2)
    $cx = $b.X + $b.Width / 2; $cy = $b.Y + $b.Height / 2
    for ($j = -$ny; $j -le $ny; $j++) { for ($i = -$nx; $i -le $nx; $i++) {
        $x = [single]($cx + $i * $pitch); $y = [single]($cy + $j * $pitch)
        if ($glyph -and $glyph.IsVisible($x, $y)) { $g.FillEllipse($lit, $x - $r, $y - $r, 2 * $r, 2 * $r) }
        elseif ($area.IsVisible($x, $y)) { $g.FillEllipse($dim, $x - $r * 0.7, $y - $r * 0.7, 1.4 * $r, 1.4 * $r) }
    } }
}
function Get-Outline($path, $width) {
    $p = New-Object Drawing.Pen ([Drawing.Color]::Black), $width; $p.LineJoin = 'Miter'; $q = $path.Clone(); $q.Widen($p); $q.FillMode = 'Winding'; , $q
}
function Get-Glyph($kind, $c, $s) {
    switch ($kind) {
        'triangle' { , (Get-Outline (Get-Poly @(@($c, ($c - $s * 1.02)), @(($c + $s * 1.0), ($c + $s * 0.72)), @(($c - $s * 1.0), ($c + $s * 0.72)))) ($s * 0.33)) }
        'square' { , (Get-Outline (Get-Poly @(@(($c - $s * 0.8), ($c - $s * 0.8)), @(($c + $s * 0.8), ($c - $s * 0.8)), @(($c + $s * 0.8), ($c + $s * 0.8)), @(($c - $s * 0.8), ($c + $s * 0.8)))) ($s * 0.33)) }
        'circle' { , (Get-Outline (Get-Disc $c $c ($s * 0.88)) ($s * 0.33)) }
        'cross' {
            $p = New-Object Drawing.Drawing2D.GraphicsPath; $p.FillMode = 'Winding'; $k = $s * 0.86; $t = $s * 0.24
            foreach ($d in 1, -1) { $p.AddPolygon([Drawing.PointF[]]@(
                (New-Object Drawing.PointF ($c - $k - $t * $d), ($c - $k * $d + $t)), (New-Object Drawing.PointF ($c - $k + $t * $d), ($c - $k * $d - $t)),
                (New-Object Drawing.PointF ($c + $k + $t * $d), ($c + $k * $d - $t)), (New-Object Drawing.PointF ($c + $k - $t * $d), ($c + $k * $d + $t)))) }
            , $p
        }
    }
}
function Draw-Word($g, $text, $cx, $cy, $size, $color) {
    $p = New-Object Drawing.Drawing2D.GraphicsPath
    $p.AddString($text, $family, 0, [single]$size, (New-Object Drawing.PointF 0, 0), [Drawing.StringFormat]::GenericTypographic)
    $m = New-Object Drawing.Drawing2D.Matrix; $m.Shear(-$Lean, 0); $p.Transform($m)
    $b = $p.GetBounds(); $m = New-Object Drawing.Drawing2D.Matrix
    $m.Translate([single]($cx - $b.X - $b.Width / 2), [single]($cy - $b.Y - $b.Height / 2)); $p.Transform($m)
    $br = New-Object Drawing.SolidBrush $color; $g.FillPath($br, $p); $br.Dispose()
}

# An arcade push button: collar, red ring, plunger with its lamps.
function Draw-Button($g, $w, $down, $glyph, $word) {
    $c = $w / 2
    Fill-Fade $g (Get-Disc $c $c ($c - 2)) (C 255 '2C2C31') (C 255 '070708')
    Stroke $g (Get-Disc $c $c ($c * 0.885)) $(if ($down) { [Drawing.Color]::White } else { C 255 $Red }) ($c * 0.07)
    $cap = Get-Disc $c $c ($c * 0.80)
    if ($down) { Fill-Fade $g $cap (C 255 'B80F17') (C 255 'F5333A') } else { Fill-Fade $g $cap (C 255 '232328') (C 255 '0B0B0D') }
    if ($glyph) {
        $shape = Get-Glyph $glyph $c ($c * 0.46)
        $under = New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(120, 255, 255, 255)); $g.FillPath($under, $shape)
        Draw-Lamps $g (Get-Disc $c $c ($c * 0.74)) $shape ($c * 0.073) $(if ($down) { C 60 '3A0004' } else { C 20 'FFFFFF' })
    } else {
        Draw-Lamps $g (Get-Disc $c $c ($c * 0.74)) $null ($c * 0.085) $(if ($down) { C 60 '3A0004' } else { C 16 'FFFFFF' })
        Draw-Word $g $word $c $c ($c * 0.72) ([Drawing.Color]::White)
    }
    $shine = New-Object Drawing.Pen (C 70 'FFFFFF'), ($c * 0.022)
    $r = $c * 0.785; $g.DrawArc($shine, [single]($c - $r), [single]($c - $r), [single](2 * $r), [single](2 * $r), 205, 130)
}

# A blade, slanted / on the left hand and \ on the right, with the red line on its outer edge.
function Draw-Blade($g, $w, $h, $down, $mirror, $word, $size, $edge) {
    $l = $h * $Lean * 1.6; $i = 3
    $pts = if ($mirror) { @(@($i, $i), @(($w - $l - $i), $i), @(($w - $i), ($h - $i)), @(($l + $i), ($h - $i))) } else { @(@(($l + $i), $i), @(($w - $i), $i), @(($w - $l - $i), ($h - $i)), @($i, ($h - $i))) }
    $body = Get-Poly $pts
    if ($down) { Fill-Fade $g $body (C 255 'B80F17') (C 255 'F5333A') } else { Fill-Fade $g $body (C 255 '27272C') (C 255 '0A0A0C') }
    Draw-Lamps $g $body $null ($h * 0.055) $(if ($down) { C 55 '3A0004' } else { C 14 'FFFFFF' })
    Stroke $g $body (C 60 'FFFFFF') 3
    if ($edge) {
        $t = $w * 0.045; $g.SetClip($body)
        $line = if ($mirror) { Get-Poly @(@(($w - $l - $i - $t), 0), @(($w - $l), 0), @($w, $h), @(($w - $i - $t), $h)) } else { Get-Poly @(@($l, 0), @(($l + $i + $t), 0), @(($i + $t), $h), @(0, $h)) }
        $br = New-Object Drawing.SolidBrush $(if ($down) { [Drawing.Color]::White } else { C 255 $Red }); $g.FillPath($br, $line); $g.ResetClip()
    }
    Draw-Word $g $word ($w / 2) ($h / 2) $size ([Drawing.Color]::White)
}

# A direction: a key cut to a point at the centre of the pad, its arrow in lamps at the outer end.
function Draw-Direction($g, $w, $h, $down, $turn) {
    # Drawn pointing up, then turned; sizes are of the upright key.
    $kw = if ($turn % 180) { $h } else { $w }; $kh = if ($turn % 180) { $w } else { $h }
    $g.TranslateTransform($w / 2, $h / 2); $g.RotateTransform($turn); $g.TranslateTransform(-$kw / 2, -$kh / 2)
    $i = 3; $cut = $kw * 0.12
    $key = Get-Poly @(@(($i + $cut), $i), @(($kw - $i - $cut), $i), @(($kw - $i), ($i + $cut)), @(($kw - $i), ($kh * 0.64)), @(($kw / 2), ($kh - $i)), @($i, ($kh * 0.64)), @($i, ($i + $cut)))
    if ($down) { Fill-Fade $g $key (C 255 'B80F17') (C 255 'F5333A') } else { Fill-Fade $g $key (C 255 '27272C') (C 255 '0A0A0C') }
    $c = $kw / 2; $y = $kh * 0.36; $s = $kw * 0.27
    $arrow = Get-Poly @(@($c, ($y - $s * 0.85)), @(($c + $s), ($y + $s * 0.55)), @(($c - $s), ($y + $s * 0.55)))
    $under = New-Object Drawing.SolidBrush ([Drawing.Color]::FromArgb(120, 255, 255, 255)); $g.FillPath($under, $arrow)
    Draw-Lamps $g $key $arrow ($kw * 0.056) $(if ($down) { C 55 '3A0004' } else { C 14 'FFFFFF' })
    Stroke $g $key (C 60 'FFFFFF') 3
    $g.SetClip($key); $br = New-Object Drawing.SolidBrush $(if ($down) { [Drawing.Color]::White } else { C 255 $Red })
    $g.FillRectangle($br, 0, 0, [single]$kw, [single]($i + $kw * 0.045)); $g.ResetClip()
}

foreach ($down in $false, $true) {
    $s = if ($down) { '_pressed' } else { '' }
    foreach ($k in 'cross', 'circle', 'square', 'triangle') { Draw-Image "ic_controller_${k}_button$s" 384 384 { param($g, $w, $h) Draw-Button $g $w $down $k $null } }
    foreach ($k in 'l3', 'r3') { Draw-Image "ic_controller_${k}_button$s" 256 256 { param($g, $w, $h) Draw-Button $g $w $down $null $k.ToUpper() } }
    foreach ($k in 1..4) { Draw-Image "ic_controller_macro${k}_button$s" 256 256 { param($g, $w, $h) Draw-Button $g $w $down $null "M$k" } }
    foreach ($k in 'l1', 'r1') { Draw-Image "ic_controller_${k}_button$s" 512 250 { param($g, $w, $h) Draw-Blade $g $w $h $down ($k[0] -eq 'r') $k.ToUpper() 140 $true } }
    foreach ($k in 'l2', 'r2') { Draw-Image "ic_controller_${k}_button$s" 512 310 { param($g, $w, $h) Draw-Blade $g $w $h $down ($k[0] -eq 'r') $k.ToUpper() 160 $true } }
    foreach ($k in 'select', 'start') { Draw-Image "ic_controller_${k}_button$s" 512 210 { param($g, $w, $h) Draw-Blade $g $w $h $down $false $k.ToUpper() 88 $false } }
    foreach ($d in @('up', 0, 270, 312), @('down', 180, 270, 312), @('left', 270, 318, 264), @('right', 90, 318, 264)) { Draw-Image "ic_controller_$($d[0])_button$s" $d[2] $d[3] { param($g, $w, $h) Draw-Direction $g $w $h $down $d[1] } }
}

# The stick: a dark gate with four red marks, and the ball top every cabinet had.
Draw-Image 'ic_controller_analog_base' 512 512 { param($g, $w, $h)
    $c = $w / 2
    $br = New-Object Drawing.SolidBrush (C 150 '0A0A0C'); $g.FillPath($br, (Get-Disc $c $c ($c - 4)))
    Draw-Lamps $g (Get-Disc $c $c ($c * 0.86)) $null 15 (C 24 'FFFFFF')
    Stroke $g (Get-Disc $c $c ($c * 0.955)) (C 255 '1D1D21') ($c * 0.075)
    Stroke $g (Get-Disc $c $c ($c * 0.99 - 2)) (C 70 'FFFFFF') 3
    $p = New-Object Drawing.Pen (C 255 $Red), ($c * 0.075); $r = $c * 0.955
    foreach ($a in 0, 90, 180, 270) { $g.DrawArc($p, [single]($c - $r), [single]($c - $r), [single](2 * $r), [single](2 * $r), $a - 11, 22) }
}
Draw-Image 'ic_controller_analog_stick' 512 512 { param($g, $w, $h)
    $c = $w / 2; $ball = Get-Disc $c $c ($c - 6)
    $b = New-Object Drawing.Drawing2D.PathGradientBrush $ball
    $b.CenterPoint = New-Object Drawing.PointF ($c * 0.74), ($c * 0.62)
    $mix = New-Object Drawing.Drawing2D.ColorBlend 5
    $mix.Colors = @((C 255 '4A0408'), (C 255 '9C0E15'), (C 255 $Red), (C 255 'F8484E'), (C 255 'FF9A9C')); $mix.Positions = @(0, 0.22, 0.58, 0.88, 1)
    $b.InterpolationColors = $mix; $g.FillPath($b, $ball)
    Stroke $g $ball (C 255 '2A0204') 5
    $g.TranslateTransform([single]($c * 0.70), [single]($c * 0.50)); $g.RotateTransform(-32)
    $gloss = New-Object Drawing.Drawing2D.GraphicsPath; $gloss.AddEllipse([single](-$c * 0.27), [single](-$c * 0.13), [single]($c * 0.54), [single]($c * 0.26))
    $b = New-Object Drawing.Drawing2D.PathGradientBrush $gloss; $b.CenterColor = C 235 'FFFFFF'; $b.SurroundColors = @((C 0 'FFFFFF')); $g.FillPath($b, $gloss)
}

# The strip in the Skins list.
Draw-Image 'preview' 1048 112 { param($g, $w, $h)
    $g.InterpolationMode = 'HighQualityBicubic'; $x = 8
    foreach ($k in 'up_button', 'left_button', 'right_button', 'down_button', 'triangle_button', 'circle_button', 'cross_button', 'square_button', 'l1_button', 'r1_button', 'analog_stick') {
        $i = [Drawing.Image]::FromFile((Join-Path $out "ic_controller_$k.png"))
        $s = [Math]::Min(80 / $i.Height, 98 / $i.Width); $iw = $i.Width * $s; $ih = $i.Height * $s
        $g.DrawImage($i, [single]$x, [single](($h - $ih) / 2), [single]$iw, [single]$ih); $x += $iw + 9; $i.Dispose()
    }
}
