#!/usr/bin/env bash

restore_verzeichnisse_schreibbar() {
  local verzeichnis=$1
  [[ -d $verzeichnis && ! -L $verzeichnis ]] || return 1
  find -P "$verzeichnis" -type d -exec chmod u+w {} +
}
