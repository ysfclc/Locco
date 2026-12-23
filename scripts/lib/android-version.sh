#!/usr/bin/env bash

# Read the single application version declaration from the Android Gradle config.
# Export the values through LOCCO_VERSION_CODE and LOCCO_VERSION_NAME.
locco_read_gradle_version() {
  local gradle_config="$1"
  local -a code_lines=() name_lines=()
  local version_code_pattern='^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*([0-9]+)[[:space:]]*$'
  local version_name_pattern='^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"([^"]+)"[[:space:]]*$'

  if [[ ! -f "$gradle_config" ]]; then
    echo "Android Gradle configuration not found: $gradle_config" >&2
    return 1
  fi

  mapfile -t code_lines < <(grep -E '^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*[0-9]+[[:space:]]*$' "$gradle_config" || true)
  mapfile -t name_lines < <(grep -E '^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"[^"]+"[[:space:]]*$' "$gradle_config" || true)

  if [[ ${#code_lines[@]} -ne 1 || ${#name_lines[@]} -ne 1 ]]; then
    echo "Expected exactly one versionCode and versionName in $gradle_config." >&2
    return 1
  fi

  if [[ "${code_lines[0]}" =~ $version_code_pattern ]]; then
    LOCCO_VERSION_CODE="${BASH_REMATCH[1]}"
  else
    echo "Could not parse versionCode in $gradle_config." >&2
    return 1
  fi

  if [[ "${name_lines[0]}" =~ $version_name_pattern ]]; then
    LOCCO_VERSION_NAME="${BASH_REMATCH[1]}"
  else
    echo "Could not parse versionName in $gradle_config." >&2
    return 1
  fi
}
