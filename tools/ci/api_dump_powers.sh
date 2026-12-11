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

# Filtered member lists of the big classes (only the members the powers code might call).
for fq in net.minecraft.world.level.Level net.minecraft.world.entity.player.Player net.minecraft.world.entity.Entity \
  net.minecraft.server.MinecraftServer net.minecraft.server.level.ServerLevel net.minecraft.world.entity.LivingEntity \
  net.minecraft.world.entity.TamableAnimal net.minecraft.world.entity.projectile.Projectile; do
  echo "===== $fq (filtered)" >> "$OUT/api-powers.txt"
  javap -p -cp "$CP" "$fq" 2>&1 | grep -E 'mayInteract|blockActionRestricted|createCommandSourceStack|getTags|getEntity\(|getEntities|hurtServer|setDeltaMovement|isOwnedBy|getServer|playSound|sendParticles|addFreshEntity|isPickable|getKnownMovement|setInvisible|hurtMarked|getCommands|setNoGravity|getUUID' >> "$OUT/api-powers.txt"
  echo >> "$OUT/api-powers.txt"
done

wc -c "$OUT/api-powers.txt"
exit 0
