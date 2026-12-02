#!/usr/bin/env bash
# Diagnostic only. Lists the exact Minecraft class members the client renderer / mixins rely on,
# so mixin targets are written from facts instead of guesses.
# Output goes to /tmp/ci/api-*.txt and is published on the ci-logs branch by the workflow.
set +e
OUT=/tmp/ci
mkdir -p "$OUT"
: > "$OUT/api-index.txt"
: > "$OUT/api-skin.txt"
: > "$OUT/api-render.txt"
: > "$OUT/api-hand.txt"

JARS=""
while IFS= read -r jar; do
  if unzip -Z1 "$jar" 2>/dev/null | grep -q -E '^net/minecraft/(client/Minecraft|world/entity/Avatar)\.class$'; then
    JARS="$JARS $jar"
  fi
done < <(find "$HOME/.gradle" "${GITHUB_WORKSPACE:-.}/.gradle" -type f -name '*.jar' 2>/dev/null | grep -v -e '-sources' | sort -u)

{
  echo "minecraft jars found:"
  for j in $JARS; do echo "  $j"; done
  echo
  echo "classes mentioning avatar / skin / model / hand:"
  for j in $JARS; do unzip -Z1 "$j" 2>/dev/null; done \
    | grep -i -E 'avatar|skin|PlayerModel|ClientAsset|PlayerInfo|ItemInHand|HumanoidArm' \
    | grep '\.class$' | sort -u
} >> "$OUT/api-index.txt"

CP=$(echo $JARS | tr ' ' ':')

dump() {
  local out="$1" pat="$2"
  for j in $JARS; do unzip -Z1 "$j" 2>/dev/null; done \
    | grep -E "^(net/minecraft|com/mojang/blaze3d)/.*/(${pat})\.class\$" | sort -u \
    | while IFS= read -r c; do
        fq=$(echo "${c%.class}" | tr '/' '.')
        echo "===== $fq" >> "$out"
        javap -p -s -cp "$CP" "$fq" >> "$out" 2>&1
        echo >> "$out"
      done
}

dump "$OUT/api-skin.txt"   'PlayerSkin|PlayerModelType|ClientAsset(\$[A-Za-z0-9_]+)?|AbstractClientPlayer|ClientAvatarEntity|ClientAvatarState|PlayerInfo|DefaultPlayerSkin|Avatar|PlayerModelPart|Identifier'
dump "$OUT/api-render.txt" 'AvatarRenderer|AvatarRenderState|PlayerModel|HumanoidModel|HumanoidRenderState|LivingEntityRenderState|LivingEntityRenderer|EntityRenderer|EntityRenderDispatcher|EntityRenderState|ModelPart|PoseStack'
dump "$OUT/api-hand.txt"   'ItemInHandRenderer|ItemInHandLayer|PlayerItemInHandLayer|HumanoidArm'

wc -c "$OUT"/api-*.txt
exit 0
