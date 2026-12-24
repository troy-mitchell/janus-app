#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-only
#
# Makes the launcher icon of ui:screens from icon.png: 108 dp in each density. Needs ImageMagick 7 with
# WebP.
set -euo pipefail
cd "$(dirname "$0")"

for density in mdpi:108 hdpi:162 xhdpi:216 xxhdpi:324 xxxhdpi:432; do
    size=${density#*:}
    to=../../ui/screens/src/main/res/mipmap-${density%:*}
    mkdir -p "$to"
    # At 95 it is about 40 dB from the original, which no eye tells apart, at a third of the size
    magick icon.png -strip -alpha off -filter Lanczos -resize "${size}x$size" \
        -quality 95 -define webp:method=6 -define webp:use-sharp-yuv=true "$to/ic_launcher_background.webp"
done
