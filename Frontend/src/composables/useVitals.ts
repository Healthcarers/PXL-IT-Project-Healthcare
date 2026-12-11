import { computed, effectScope, shallowRef, watch, type EffectScope, type Ref } from "vue";
import api from "../services/refreshService.ts";
import { connected, subscribeTopic } from "../services/stompClient.ts";
import { monitorTopic, useMonitorRoom } from "./useMonitorRoom";

export type { VitalsResponse } from "../types/vitals";
import type { VitalsResponse } from "../types/vitals";

interface SharedVitalsEntry {
    key: string;
    code: string | undefined;
    vitals: Ref<VitalsResponse | null>;
    error: Ref<string>;
    refCount: number;
    receivedMessage: boolean;
    fetchVersion: number;
    unsubscribeTopic: () => void;
    scope: EffectScope;
}

const sharedEntries = new Map<string, SharedVitalsEntry>();

function roomKey(code: string | undefined): string {
    return code ? code.toUpperCase() : "__GLOBAL__";
}

async function fetchInitialVitals(entry: SharedVitalsEntry): Promise<void> {
    if (!connected.value || entry.refCount === 0 || sharedEntries.get(entry.key) !== entry) {
        return;
    }

    const version = ++entry.fetchVersion;
    try {
        const path = entry.code
            ? `/rooms/${encodeURIComponent(entry.code)}/vitals`
            : "/vitals";

        const response = await api.get<VitalsResponse>(path);

        if (
            entry.refCount > 0 &&
            sharedEntries.get(entry.key) === entry &&
            entry.fetchVersion === version &&
            !entry.receivedMessage
        ) {
            entry.vitals.value = response.data || null;
            entry.error.value = "";
        }
    } catch (cause) {
        if (
            entry.refCount > 0 &&
            sharedEntries.get(entry.key) === entry &&
            entry.fetchVersion === version &&
            !entry.receivedMessage
        ) {
            entry.error.value = "De monitorwaarden konden niet worden opgehaald.";
            console.error(entry.error.value, cause);
        }
    }
}

function acquireEntry(code: string | undefined): SharedVitalsEntry {
    const key = roomKey(code);
    const existing = sharedEntries.get(key);
    if (existing) {
        existing.refCount++;
        return existing;
    }

    const scope = effectScope(true);
    const entry: SharedVitalsEntry = {
        key,
        code,
        vitals: shallowRef<VitalsResponse | null>(null),
        error: shallowRef(""),
        refCount: 1,
        receivedMessage: false,
        fetchVersion: 0,
        unsubscribeTopic: () => {},
        scope,
    };
    sharedEntries.set(key, entry);

    entry.unsubscribeTopic = subscribeTopic<VitalsResponse | { available: false }>(
        monitorTopic(code, "vitals"),
        (msg) => {
            if (entry.refCount === 0 || sharedEntries.get(key) !== entry) return;

            entry.receivedMessage = true;
            entry.vitals.value = "available" in msg ? null : msg;
            entry.error.value = "";
        }
    );

    scope.run(() => {
        watch(
            connected,
            (isConnected) => {
                if (isConnected) {
                    void fetchInitialVitals(entry);
                } else {
                    entry.receivedMessage = false;
                    entry.vitals.value = null;
                    entry.error.value = "";
                }
            },
            { immediate: true }
        );
    });

    return entry;
}

function releaseEntry(entry: SharedVitalsEntry): void {
    entry.refCount--;
    if (entry.refCount > 0) return;

    entry.fetchVersion++;
    entry.scope.stop();
    entry.unsubscribeTopic();
    if (sharedEntries.get(entry.key) === entry) {
        sharedEntries.delete(entry.key);
    }
}

export function useVitals() {
    const room = useMonitorRoom();
    const activeEntry = shallowRef<SharedVitalsEntry | null>(null);

    watch(
        room,
        (code, _, onCleanup) => {
            const entry = acquireEntry(code);
            activeEntry.value = entry;
            onCleanup(() => {
                if (activeEntry.value === entry) {
                    activeEntry.value = null;
                }
                releaseEntry(entry);
            });
        },
        { immediate: true }
    );

    const vitals = computed(() => activeEntry.value?.vitals.value ?? null);
    const error = computed(() => activeEntry.value?.error.value ?? "");

    return { vitals, error };
}
