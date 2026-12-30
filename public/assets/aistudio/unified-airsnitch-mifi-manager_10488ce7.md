# airsnitch + mifi-manager Terpadu

> Penggabungan Lossless (Retensi Skill 100%): **vanhoefm/airsnitch** + **developmentrewind-arch/mifi-manager**

## Statistik Retensi
- Dependensi A: 6/6 terjaga
- Dependensi B: 10/10 terjaga
- Modul A: 5/5 terjaga
- Modul B: 3/3 terjaga
- Monorepo Poliglot: Ya
- Semua Bahasa: C, TypeScript, TypeScript (TSX), C/C++ Header, Python, JSON, Java, HTML, CSS, C++, PHP, XML

## Struktur Folder Terpadu

- `dependencies/` [A] — Preserve directly from airsnitch (no conflict)
- `airsnitch/` [A] — Preserve directly from airsnitch (no conflict)
- `src/` [B] — Preserve directly from mifi-manager (no conflict)
- `/` [merged] — Unify root entry configs; keep unique scripts/files from both repos
- `library/` [A] — Preserve directly from airsnitch (no conflict)
- `server_triggered_port_restoration/` [A] — Preserve directly from airsnitch (no conflict)
- `android-native/` [B] — Preserve directly from mifi-manager (no conflict)

## Manifest Gabungan Siap Pakai

### `services/node-app/package.json`

```json
{
  "name": "airsnitch-mifi-manager-unified",
  "version": "1.0.0",
  "private": true,
  "description": "Penggabungan lossless 100% dari vanhoefm/airsnitch dan developmentrewind-arch/mifi-manager",
  "dependencies": {
    "@tailwindcss/vite": "^4.1.4",
    "@types/react": "^19.1.2",
    "@types/react-dom": "^19.1.2",
    "@vitejs/plugin-react": "^4.4.1",
    "lucide-react": "^0.511.0",
    "qrcode-generator": "^2.0.4",
    "react": "^19.1.0",
    "react-dom": "^19.1.0",
    "tailwindcss": "^4.1.4",
    "typescript": "^5.8.3"
  },
  "devDependencies": {}
}
```

### `services/python-core/requirements.txt`

```text
# Gabungan dependensi Python (vanhoefm/airsnitch + developmentrewind-arch/mifi-manager)
mpmath==1.3.0  # asal: A
pbkdf2==1.3  # asal: A
pycryptodome==3.9.7  # asal: A
scapy==2.6.1  # asal: A
sympy==1.13.3  # asal: A
wheel==0.45.1  # asal: A
```

### `workspace.layout.yaml`

```yaml
# Strategi Monorepo Poliglot Terpadu
name: airsnitch-mifi-manager-unified
strategy: multi-service-monorepo
services:
  - name: airsnitch
    source: vanhoefm/airsnitch
    path: ./services/airsnitch
  - name: mifi-manager
    source: developmentrewind-arch/mifi-manager
    path: ./services/mifi-manager
  - name: integration-bridge
    role: API Gateway / Kontrak Bersama / Event Bus
    path: ./packages/bridge
```
