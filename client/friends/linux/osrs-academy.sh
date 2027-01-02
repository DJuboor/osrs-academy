#!/bin/sh
# OSRS Academy on Linux (README.txt): run this to play (double-click and "Run", or ./osrs-academy.sh in a terminal).
# client/justfile friends-zips writes it with the server's own name in OSRS Academy's place. Run from the downloaded
# folder, it installs the game in ~/.local/share/osrs-academy and starts it from there, so the download can be deleted:
# what the installed game keeps (the jar it updated itself to, saved logins, settings) stays, and the download's jar
# takes its place only when it is a newer build (its stamp). Each start writes the app menu's entry, whose
# StartupWMClass is the window's class (-Dacademy.window_class: AcademyBrand).
cd "$(dirname "$0")" || exit 1
if [ ! -x runtime/bin/java ]; then
  echo "The game has to be unzipped first: unzip the downloaded file, then run osrs-academy.sh in the new folder." >&2
  exit 1
fi
here=$(pwd)
share="${XDG_DATA_HOME:-$HOME/.local/share}"
home="$share/osrs-academy"
if [ "$here" != "$home" ]; then
  stamp() { # the jar's build stamp (academy-stamp.txt); 0: unreadable, so the installed jar stays (it updates itself)
    s=$(unzip -p "$1" academy-stamp.txt 2>/dev/null || python3 -c 'import sys,zipfile; print(zipfile.ZipFile(sys.argv[1]).read("academy-stamp.txt").decode())' "$1" 2>/dev/null)
    s=$(printf %s "$s" | tr -d '[:space:]'); case $s in ''|*[!0-9]*) echo 0 ;; *) echo "$s" ;; esac
  }
  mkdir -p "$home" || exit 1
  newer=yes
  if [ -f "$home/client.jar" ] && [ "$(stamp client.jar)" -le "$(stamp "$home/client.jar")" ] 2>/dev/null; then newer=no; fi
  for f in *; do
    [ "$f" = client.jar ] && continue
    # a folder that was played from holds settings and history of its own: never over the installed game's
    case $f in runelite-settings.*|settings-*|academy-settings.json|menu-swaps.txt|academy-window.json) [ -e "$home/$f" ] && continue ;; esac
    if [ "$f" = title ] && [ -f "$home/title/accounts.json" ]; then # the saved logins stay
      for t in title/*; do [ "$t" = title/accounts.json ] || cp -R "$t" "$home/title/" || exit 1; done
      continue
    fi
    rm -rf "${home:?}/$f.new" && cp -R "$f" "$home/$f.new" && rm -rf "${home:?}/$f" && mv "$home/$f.new" "$home/$f" || exit 1
  done
  if [ "$newer" = yes ]; then cp client.jar "$home/client.jar" && rm -f "$home/client.jar.sig" "$home/client.jar.new" "$home/client.jar.new.sig"; fi
  echo "OSRS Academy is installed in $home and in your app menu: you can delete this downloaded folder."
  exec "$home/osrs-academy.sh" "$@"
fi
apps="$share/applications"
if mkdir -p "$apps" 2>/dev/null; then
  cat > "$apps/osrs-academy.desktop.tmp" <<DESKTOP
[Desktop Entry]
Type=Application
Name=OSRS Academy
Comment=Play OSRS Academy
Exec="$home/osrs-academy.sh"
Path=$home
Icon=$home/icon.png
Terminal=false
Categories=Game;
StartupWMClass=OSRS Academy
DESKTOP
  mv -f "$apps/osrs-academy.desktop.tmp" "$apps/osrs-academy.desktop"
fi
exec runtime/bin/java -Dacademy.window_class="OSRS Academy" -jar client.jar --config config.json "$@"
