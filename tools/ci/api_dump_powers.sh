#!/usr/bin/env bash
# Diagnostic only. Lists the exact Minecraft class members that the powers code relies on.
# Output goes to /tmp/ci/api-powers.txt and is published on the ci-logs branch by the workflow.
set +e
OUT=/tmp/ci
mkdir -p "$OUT"
: > "$OUT/api-powers.txt"

JARS=""
while IFS= read -r jar; do
  if unzip -Z1 "$jar" 2>/dev/null | grep -q -E '^net/minecraft/world/entity/Avatar\.class$'; then
    JARS="$JARS $jar"
  fi
done < <(find "$HOME/.gradle" "${GITHUB_WORKSPACE:-.}/.gradle" -type f -name '*.jar' 2>/dev/null | grep -v -e '-sources' | sort -u)

CP=$(echo $JARS | tr ' ' ':')

for j in $JARS; do unzip -Z1 "$j" 2>/dev/null; done \
  | grep -E '^net/minecraft/(commands/Commands|commands/CommandSourceStack|server/network/ServerGamePacketListenerImpl|world/entity/Display|world/entity/Display\$BlockDisplay|world/entity/Display\$ItemDisplay|world/item/ItemCooldowns|core/particles/BlockParticleOption)\.class$' | sort -u \
  | while IFS= read -r c; do
      fq=$(echo "${c%.class}" | tr '/' '.')
      echo "===== $fq" >> "$OUT/api-powers.txt"
      javap -p -cp "$CP" "$fq" >> "$OUT/api-powers.txt" 2>&1
      echo >> "$OUT/api-powers.txt"
    done

wc -c "$OUT/api-powers.txt"
exit 0
