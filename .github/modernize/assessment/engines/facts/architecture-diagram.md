# Architecture Diagram

The repository contains a Spring Boot backend with core and edge profiles, plus TypeScript kiosk scan and outbox logic. The Web Portal UI and the external mocks remain planned scaffolding rather than complete applications.

## Application Architecture

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
~~~mermaid
flowchart TD
    subgraph Clients["Client Layer"]
        EmployeePhone["Employee phone"]
        KioskPhone["Kiosk phone logic"]
        Turnstile["Turnstile device or mock"]
    end
    subgraph Services["Application Layer"]
        Core["Core Service Spring Boot"]
        Edge["Edge Service Spring Boot"]
        QR["QR signing and verification"]
        Attendance["Attendance intake"]
        Config["Configuration sync"]
    end
    subgraph Storage["Data Layer"]
        CoreDB[("PostgreSQL core")]
        EdgeDB[("PostgreSQL edge")]
        Broker["RabbitMQ"]
    end

    EmployeePhone -->|"HTTPS REST planned"| Core
    Core --> QR
    KioskPhone -->|"HTTPS REST"| Edge
    KioskPhone -->|"LAN HTTP"| Turnstile
    Edge --> Attendance
    QR --> CoreDB
    Attendance --> EdgeDB
    Core -->|"config snapshots"| Broker
    Broker --> Config
    Edge -->|"attendance events"| Broker
    Broker --> Core
~~~

### Technology Stack Summary

| Layer | Technology | Version | Purpose |
|---|---|---|---|
| Backend | Java and Spring Boot | Java 21, Spring Boot 4.1.2 | Core and edge roles in one codebase |
| Kiosk logic | TypeScript | TypeScript 7 | QR verification, scan workflow and outbox |
| Database | PostgreSQL | 16 | Core and edge schemas |
| Messaging | RabbitMQ | 3.13 | Edge attendance events and core configuration snapshots |
| Web UI | React and Vite | Planned | Web Portal and kiosk PWA user interface |

### Data Storage & External Services

PostgreSQL stores the core and edge data in separate schemas and deployments. RabbitMQ carries attendance events from edge to core and configuration snapshots from core to edge. The kiosk outbox and cached QR configuration use IndexedDB. Turnstile and HR integrations are specified by contracts or report design; their mock applications are not scaffolded.

### Key Architectural Decisions

- One Spring Boot codebase uses `core` and `edge` profiles; edge code does not access core tables.
- Ed25519 private signing keys stay at core; kiosks verify QR codes with public keys.
- Kiosk persists an attendance event before issuing the turnstile open command.

## Component Relationships

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
~~~mermaid
flowchart LR
    subgraph cBackend["Backend Modules"]
        cIdentity["identity"]
        cQR["qr"]
        cGate["gate"]
        cAttendance["attendance"]
        cSync["edgesync"]
        cAudit["audit"]
        cShared["shared"]
        cIdentity -->|"uses"| cShared
        cQR -->|"uses"| cShared
        cGate -->|"uses"| cShared
        cAttendance -->|"uses"| cShared
        cIdentity -->|"publishes config"| cSync
        cQR -->|"publishes keys"| cSync
        cGate -->|"publishes kiosks"| cSync
        cGate -->|"uses public API"| cQR
        cAttendance -->|"uses public API"| cQR
        cGate -->|"writes audit"| cAudit
        cAttendance -->|"writes audit"| cAudit
    end
    subgraph cKiosk["Kiosk Packages"]
        cScan["scan"]
        cVerify["qr"]
        cOutbox["outbox"]
        cScan -->|"verifies"| cVerify
        cScan -->|"persists"| cOutbox
    end
    cEdgeAPI["Edge REST API"]
    cScan -->|"claims QR"| cEdgeAPI
    cOutbox -->|"uploads events"| cEdgeAPI
~~~

### Component Inventory

| Component | Layer | Type | Responsibility |
|---|---|---|---|
| `identity` | Backend | Spring Modulith module | Session authentication and employee status |
| `qr` | Backend | Spring Modulith module | QR payload, Ed25519 signing, public key catalogue and verification |
| `gate` | Backend | Spring Modulith module | Kiosk API, scan claims, kiosk configuration and revocation |
| `attendance` | Backend | Spring Modulith module | Event ingestion, persistence, deduplication and RabbitMQ relay |
| `edgesync` | Backend | Spring Modulith module | Transfer configuration snapshots from core to edge |
| `audit` | Backend | Spring Modulith module | Append-only audit records |
| `shared` | Backend | Shared module | Profiles, security, roles and problem responses |
| `scan` | Kiosk | TypeScript package | Coordinates verification, claim, outbox and gate opening |
| `qr` | Kiosk | TypeScript package | Parses QR v1 and verifies Ed25519 locally |
| `outbox` | Kiosk | TypeScript package | IndexedDB event persistence and synchronization |
