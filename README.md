<div align="center">
  <a href="https://github.com/yigit-guven/Vault-UI">
    <img src="https://raw.githubusercontent.com/yigit-guven/Vault-UI/363106241f88599aadba3ed16e624a2dd54202da/src/main/resources/logo.png" width="128">
  </a>
  <h1>Create: Vault UI</h1>
  <p><strong>A universal multi-version, cross-loader interface for Create's Item Vaults — powered by <a href="https://github.com/reveltechnologies/Create-Shared">Create: Shared</a> and <a href="https://github.com/reveltechnologies/Revel-Lib">Revel Lib</a>.</strong></p>
</div>

---

## Features

- **Unified Storage View**: Aggregates identical stacks across the entire Item Vault structure with compact counts (`1.2k`, `1.5M`).
- **Fullness Tracking**: Real-time fullness bar tracking both item totals and occupied slots, plus hover tooltip stats.
- **Searching & Sorting**: Built-in search bar and sorting by **Most Items**, **Last Edited**, **Name (A-Z)**, and **Mod ID**.
- **Adaptive Themes**: Light mode, Dark mode, and dynamic **Create: Vibrant Vaults** color tinting.
- **Server Transfer Controls**: Configurable flags to prevent direct vault withdrawals or deposits.
- **Multi-Version & Cross-Loader**: Single universal Java 17 JAR targeting **Forge**, **NeoForge**, and **Fabric** via Create: Shared and Revel Lib.

---

## Requirements

- **Create**
- **[Create: Shared](https://github.com/reveltechnologies/Create-Shared)**
- **[Revel Lib](https://github.com/reveltechnologies/Revel-Lib)**

## Usage

1. **Open UI**: Right-click any block of a Create Item Vault (or compatible Vibrant Vault).
2. **Expand Vault**: Hold an Item Vault block while right-clicking (or sneak-click) to place/expand normally.
3. **Deposit / Withdraw**: Click an item to withdraw up to a stack, or click **`+`** to deposit your held item.

---

## Development

```bash
# Build universal common JAR
./gradlew buildCommon

# Launch a dev client with Create, Create Shared, Revel Lib, and Vault UI
./gradlew runclient neoforge 1.21.1
./gradlew runclient forge 1.20.1
./gradlew runclient fabric 1.21.1
```

---

## Links

- **Modrinth:** [vault-ui](https://modrinth.com/mod/vault-ui)
- **CurseForge:** [vault-ui](https://www.curseforge.com/minecraft/mc-mods/vault-ui)
- **Create: Shared:** [reveltechnologies/Create-Shared](https://github.com/reveltechnologies/Create-Shared)
- **Revel Lib:** [reveltechnologies/Revel-Lib](https://github.com/reveltechnologies/Revel-Lib)

Licensed under **LGPL-3.0-only**.
