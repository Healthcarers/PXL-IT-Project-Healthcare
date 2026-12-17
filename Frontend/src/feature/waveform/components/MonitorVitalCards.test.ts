import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { VitalsResponse } from '../../vitals/composable/useVitals';
import { useChannelActive } from '../../../websocket/useChannelActive';
import Etco2Card from './Etco2Card.vue';
import HeartRateCard from './HeartRateCard.vue';
import IbpCard from './IbpCard.vue';
import NibpCard from './NibpCard.vue';
import SpO2Card from './SpO2Card.vue';

const stubs = vi.hoisted(() => {
  const listeners = new Set<(message: VitalsResponse) => void>();
  return {
    listeners,
    emit(message: VitalsResponse) {
      listeners.forEach((listener) => listener(message));
    },
    subscribe: vi.fn((_topic: string, receive: (message: VitalsResponse) => void) => {
      listeners.add(receive);
      return () => {
        listeners.delete(receive);
      };
    }),
  };
});

vi.mock('../../../websocket/stompClient.ts', async () => {
  const { ref } = await import('vue');
  return { connected: ref(false), subscribeTopic: stubs.subscribe };
});

const rampingVitals: VitalsResponse = {
  heartRate: 75.5,
  spo2: 97.6,
  respRate: 15.2,
  etco2: 38.4,
  ampScale: 1.05,
  sysIbp: 120.4,
  diasIbp: 79.6,
  temperature: 36.74,
};

afterEach(() => {
  for (const channel of ['ecg', 'spo2', 'etco2', 'ibp', 'temperature']) {
    useChannelActive(channel).active.value = false;
  }
  stubs.listeners.clear();
});

describe('Monitor vital cards decimal suppression during ramping', () => {
  it('displays heart rate without decimals during ramping and preserves 0 for flatline', async () => {
    const wrapper = mount(HeartRateCard);
    await wrapper.get('[role="button"]').trigger('click');

    stubs.emit(rampingVitals);
    await nextTick();
    expect(wrapper.text()).toContain('76');
    expect(wrapper.text()).not.toContain('75.5');

    stubs.emit({ ...rampingVitals, heartRate: 0 });
    await nextTick();
    expect(wrapper.get('[role="button"]').text().trim()).toBe('0');

    wrapper.unmount();
  });

  it('displays SpO2 without decimals during ramping', async () => {
    const wrapper = mount(SpO2Card);
    await wrapper.get('[role="button"]').trigger('click');

    stubs.emit(rampingVitals);
    await nextTick();
    expect(wrapper.text()).toContain('98');
    expect(wrapper.text()).not.toContain('97.6');

    stubs.emit({ ...rampingVitals, spo2: 97.2 });
    await nextTick();
    expect(wrapper.text()).toContain('97');
    expect(wrapper.text()).not.toContain('97.2');

    wrapper.unmount();
  });

  it('displays etCO2 without decimals during ramping', async () => {
    const wrapper = mount(Etco2Card);
    await wrapper.get('[role="button"]').trigger('click');

    stubs.emit(rampingVitals);
    await nextTick();
    expect(wrapper.text()).toContain('38');
    expect(wrapper.text()).not.toContain('38.4');

    stubs.emit({ ...rampingVitals, etco2: 38.8 });
    await nextTick();
    expect(wrapper.text()).toContain('39');
    expect(wrapper.text()).not.toContain('38.8');

    wrapper.unmount();
  });

  it('displays IBP and NIBP without decimals in live and preview modes', async () => {
    const ibp = mount(IbpCard, { props: { preview: true } });
    const nibp = mount(NibpCard, { props: { preview: true } });

    stubs.emit(rampingVitals);
    await nextTick();

    expect(ibp.text()).toContain('120/80');
    expect(ibp.text()).not.toContain('120.4');
    expect(ibp.text()).not.toContain('79.6');

    expect(nibp.text()).toContain('120/80');
    expect(nibp.text()).not.toContain('120.4');
    expect(nibp.text()).not.toContain('79.6');

    ibp.unmount();
    nibp.unmount();
  });
});
