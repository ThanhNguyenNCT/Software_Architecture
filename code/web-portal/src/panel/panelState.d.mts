export const EVENT_ROWS: number
export const HEARTBEAT_STALE_MS: number
export const LATENCY_MAX_MS: number
export const FAILURE_MAX_PERCENT: number

export type Tone = 'ok' | 'warn' | 'bad' | 'muted'

export interface EventRow {
  key: string
  at: string | null
  eventId: string | null
  gateId: string
  employeeId: number | null
  tone: Tone
  result: string
  synced: string
  syncedTone: Tone
}

export interface KioskState {
  online: boolean
  outboxSize: number | null
  lastSyncAt: string | null
  receivedAt: number
}

export type KioskMap = Record<string, KioskState>

export interface GateConfig {
  latencyMs: number
  failureRate: number
}

export function reasonText(slug: unknown): string
export function formatClock(iso: string | null | undefined): string
export function toEventRow(name: string, data: unknown, kioskOffline: boolean): EventRow | null
export function pushEventRow(rows: EventRow[], row: EventRow | null): EventRow[]
export function applyHeartbeat(kiosks: KioskMap, data: unknown, receivedAt: number): KioskMap
export function isHeartbeatStale(kiosk: KioskState, now: number): boolean
export function anyKioskOffline(kiosks: KioskMap, now: number): boolean
export function toGateConfig(latencyMs: number, failurePercent: number): GateConfig
export function fromGateConfig(config: unknown): { latencyMs: number; failurePercent: number }
