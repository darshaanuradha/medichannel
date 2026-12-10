# CT-12 Realtime Queue & Availability Contract (`RT-01` / `RT-02`)

## Transport & Protocol
- **Endpoint:** `/ws` (Spring STOMP 1.2 WebSocket broker, explicit allowed origin `medichannel.cors.allowed-origin`).
- **Local development:** `ws://localhost:8080/ws` (or `NEXT_PUBLIC_WS_URL`).
- **HTTPS production:** Automatically resolves to `wss://<host>/ws`.
- **HTTP-Only Cookie Boundary:** Browser JavaScript never reads or receives the raw JWT from `medichannel_session`. Public RT-01/RT-02 topics contain strictly public session counts/queue numbers (zero patient PII, zero clinical fields).

## Approved Destinations & Authorization Matrix
| Destination | Purpose | Authorization | Payload Fields |
|---|---|---|---|
| `/topic/sessions/availability` | Global RT-02 slot availability changes after committed booking/cancellation | Public read-only `SUBSCRIBE` (no client `SEND`) | `eventId`, `sessionId`, `numbersRemaining`, `maxPatients`, `bookingOpen`, `updatedAt` |
| `/topic/sessions/{sessionId}/availability` | Single-session RT-02 slot availability | Public read-only `SUBSCRIBE` (no client `SEND`) | Same as above |
| `/topic/sessions/{sessionId}/queue` | Running-session RT-01 queue progress | Public read-only `SUBSCRIBE` (no client `SEND`) | `eventId`, `sessionId`, `sessionStatus`, `nowServingNumber`, `delayMinutes`, `updatedAt` |
| `/topic/consultations/{appointmentId}(/typing)?` | Private RT-03 consultation chat | Authenticated booked `CUSTOMER` or treating `DOCTOR` only (non-revoked JWT) | Encrypted at rest; never accessible anonymously or to `MANAGER`/`ADMIN` |
| `/topic/users/{userId}/notifications` | Private RT-04 customer notifications | Authenticated matching `CUSTOMER` only (non-revoked JWT) | Recipient-only notifications without clinical data |

## Client Reliability Rules
- Strict client-side destination allowlist (`isAllowedRealtimeTopic`).
- Bounded duplicate suppression by `eventId` (`StompRealtimeClient`).
- Exponential backoff reconnect (`1s -> 2s -> 4s -> 8s -> 15s max`) displaying `Live · Connected` / `Reconnecting...` UI states and triggering an authoritative REST resync on reconnect.
- Post-commit publishing (`@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)`) ensures live availability/queue frames emit only after PostgreSQL transactions commit.
