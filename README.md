# DefenderRadio 📻

**Walkie-talkies for Simple Voice Chat. Hold right-click and talk to your friends, however far away they are.**

![The walkie-talkie: waiting, talking and receiving](docs/radio.png)

<sub>Pictures are drawn from the plugin's own models, not taken in the game.</sub>

**New here?** [Install it](#install), then follow [the guide](#the-guide). It explains every item and every button.

## What it can do

- **Hold to talk**: hold right-click, and everyone with a radio on your channel hears you
- **9 channels**, and a password on the ones you want for yourself. Channel 1 is always open
- **It sounds like a radio**: a thin voice, a little crackle and short cut-outs. You can set how much
- **A real screen**: channels, who is on, lock and mute

## Install

1. Install [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) on the server. **Players need its mod in their game to talk and to hear.**
2. Download the jar from [Releases](https://github.com/DefenderMC/DefenderRadio/releases) and put it into the `plugins` folder of your Paper server.
3. Set [DefenderPack](https://github.com/DefenderMC/DefenderPack) as the server's resource pack. [Here is how](https://github.com/DefenderMC/DefenderPack#how-to-install-it). Without it the items and screens look broken.
4. Restart.

Optional: **PacketEvents**. It hides the player's own items while a screen is open.

## The guide

1. [Make a walkie-talkie](#1-make-a-walkie-talkie)
2. [Talk](#2-talk)
3. [Change the channel](#3-change-the-channel)
4. [Lock a channel](#4-lock-a-channel)
5. [It does not work?](#it-does-not-work)

### 1. Make a walkie-talkie

<img src="docs/recipes/walkie.png" width="400" alt="Walkie-Talkie: lightning rod on top, iron ingot, redstone, iron ingot, iron ingot, note block, iron ingot">

Everybody who wants to talk needs one.

### 2. Talk

1. Hold the walkie-talkie in your hand. The bar at the top shows your channel and who else is on it.
2. **Hold right-click and talk.** Let go when you are done.
3. To listen you don't have to hold it. It only has to be in your inventory.

![The walkie-talkie: waiting, talking and receiving](docs/radio.png)

When you are within 24 blocks of each other, the radio stays silent, because you hear the normal voice.

### 3. Change the channel

There are 9 channels. You only hear people on **the same channel**.

- **Quick:** Sneak + left-click goes to the next channel.
- **On the screen:** Sneak + right-click opens it. Click a number, or the arrows.

![The radio screen on an open and on a locked channel](docs/screen.png)

| Button | What it does |
|---|---|
| Arrows | The channel before or after |
| 1 to 9 | Goes to that channel. A small lock means that it needs a password |
| LOCK | Puts a password on this channel |
| MUTE | You hear nobody on the radio until you press it again |

### 4. Lock a channel

1. Go to a channel from 2 to 9. Channel 1 always stays open.
2. Open the screen and press **LOCK**.
3. Type a password. **Don't use a real one that you use anywhere else.**
4. Tell your friends. They click the number of the channel and type the password once.

Only the player who locked it can unlock it, and admins.

### It does not work?

| Problem | Answer |
|---|---|
| Nobody hears me | Everybody needs the mod Simple Voice Chat in their game. "(no voice)" behind a name in the bar means that it is not connected |
| I hear nobody | Look if MUTE is on, and if you are on the same channel |
| The channel is locked | Sneak + right-click, then click its number and type the password |

## Commands

| Command | What it does | Permission |
|---|---|---|
| `/walkie [player]` | Gives a walkie-talkie | `defender.radio` |
| `/walkie reload` | Reads `config.yml` again | `defender.radio` |
| `/recipes` | The recipes of all Defender plugins | everyone |

`defender.unlock` lets you unlock channels that others locked. OPs have both permissions.

## Settings

In `config.yml`: `stutter`, `crackle` and `radio-sound` (0.0 to 1.0), `quiet-within-blocks` (24: that close you hear the normal voice, so the radio is silent) and `screen-names`.

`screen-names` are players whose name is on the radio while they talk. Everybody else is shown as INCOMING. A new name needs pictures in the texture pack too: put it into `NAMES` in `scripts/radio.py` of DefenderPack and make the pack again.

## Build it yourself

You need Java 21 or newer and Maven.

```
mvn package
```

The jar is then `target/DefenderRadio-2.1.0.jar`.

## Good to know

- Passwords are not saved as text, only a salted hash of them.
- The inner names `stalin:` and `stalinradio` are from the first version. Items that players already own depend on them, so they stay.
- If the server used the plugin under its old name, StalinRadio, its folder is copied over at the first start.

## About

Made by Defender_XD1 for our own SMP, with a lot of help from AI. Tested on Paper 26.3.

## Licence

[GPL-3.0](LICENSE). It uses the API of PacketEvents (GPL-3.0) and of Simple Voice Chat.
