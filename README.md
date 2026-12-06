# AbyssSMP – Paper 1.21.11

The Abyss SMP superweapons for a survival server. Each weapon is earned through trials at an **Abyssal Altar**, and only one of each can exist at a time.

## Build it

You need **Java 21** and internet access, because the first build downloads the Paper API.

```
cd AbyssSMP
./gradlew build        # Windows: gradlew.bat build
```

The jar ends up in `build/libs/AbyssSMP-1.0.0.jar`. Put it in your server's `plugins/` folder and restart.

If you don't have Gradle, open the folder in IntelliJ IDEA (it's free). It will import the Gradle project. Then run the `build` task from the Gradle panel.

## How players get the weapons

1. **Craft an Abyssal Altar:** crying obsidian in the corners, echo shards on the sides, lodestone in the middle.
2. **Place it and right-click it.** A menu shows every superweapon with its **offering** (the items it costs) and its **trials**. Green means you have enough, red means you don't.
3. **Click a weapon** to pay the offering and start. Players within 15 blocks join the trial. Tempest needs 2 players.
4. Get through every stage before its timer runs out:
   - **Waves:** kill every mob in each wave.
   - **Boss:** a buffed boss with a special move (chains, blink, summon, lightning, leap, clones).
   - **Collect:** right-click the altar while holding the item to hand it in.
   - **Labyrinth** (Mazeheart): you're teleported into a maze in the sky. Stand on the gold block to escape. Ender pearls are blocked.
5. Finishing drops the weapon on the altar, and the whole server is told who claimed it.

The trial fails if everyone dies, leaves the area (40 blocks), or the timer runs out.

### Special unlocks
- **Envy:** throw the **Reaper's Scythe** on the ground with **8 Player Souls** next to it and stand close. Craft Player Souls from an enchanted golden apple surrounded by 8 echo shards. Killing a player with the Reaper's Scythe also drops one.
- **Tempest:** its trial gives a **Charged Blaze Rod** and a **Charged String** (Power X + Unbreaking X). Drop both on an Abyssal Altar to forge Tempest.

### Redline: Ascended (upgrade)
1. Throw **used diamond or netherite weapons or armor** into a **sacred fire**: soul fire or a lit soul campfire in the Nether. Every 3 pieces turn into a **Blazing Soul**, and then that fire goes out, so you need 4 different fires.
2. **Sneak + right-click** a crafting table onto the top of an Abyssal Altar. That makes it the *enchanted crafting table*.
3. Craft it:
```
Blazing Soul    Beacon    Blazing Soul
Ench. Gapple    Redline   Ench. Gapple
Blazing Soul    Pigstep   Blazing Soul
```
Redline keeps its enchantments. The upgraded beam charges in 1.5s, is wider and longer, explodes where it hits a wall, sets everything on fire, and has a shorter cooldown.

## Commands
| Command | Who | What |
|---|---|---|
| `/abyss list` | everyone | Every weapon and who claimed it |
| `/abyss trials <weapon>` | everyone | Offering and stages for a weapon |
| `/abyss give <player> <item>` | op | Give any item (weapons, altar, souls) |
| `/abyss release <weapon>` | op | Let a claimed weapon be earned again |
| `/abyss stop` | op | Stop all running trials |
| `/abyss reload` | op | Reload config.yml |
| `/qenchant <enchant> <level>` | holder | Quakitus's table in offhand: enchant your main-hand item |

## Changing things
Everything is in `plugins/AbyssSMP/config.yml`: cooldowns, damage, offerings, every trial stage (mob, waves, boss HP, special, items to collect, labyrinth size, time limits), unique weapons on/off, and recipes. Run `/abyss reload` after editing.

## Custom textures
Textures come from **AbyssSMP-ResourcePack.zip** and are on by default (`custom-textures: true`). Which texture each weapon uses is listed under `item-models` in config.yml.
