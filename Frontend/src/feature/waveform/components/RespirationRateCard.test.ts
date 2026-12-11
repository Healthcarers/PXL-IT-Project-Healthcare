import { mount } from '@vue/test-utils'
import { nextTick } from 'vue'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { useChannelActive } from '../../../websocket/useChannelActive.ts'
import RespirationRateCard from './RespirationRateCard.vue'
import type { VitalsResponse } from '../../vitals/composable/useVitals'

const stubs = vi.hoisted(() => {
  const state: { receive?: (message: VitalsResponse) => void } = {}
  return {
    state,
    subscribe: vi.fn((_topic: string, receive: (message: VitalsResponse) => void) => {
      state.receive = receive
      return vi.fn()
    }),
  }
})

vi.mock('../../../websocket/stompClient.ts', async () => {
  const { ref } = await import('vue')
  return { connected: ref(false), subscribeTopic: stubs.subscribe }
})

const initial: VitalsResponse = {
  heartRate: 75,
  spo2: 98,
  respRate: 15,
  etco2: 38,
  ampScale: 1,
  sysIbp: 120,
  diasIbp: 80,
  temperature: 36.5,
}

describe('RespirationRateCard', () => {
  afterEach(() => {
    useChannelActive('respRate').active.value = false
  })

  it('shows live respiration rate only after activation and hides it on deactivation', async () => {
    const wrapper = mount(RespirationRateCard)
    const receive = stubs.state.receive!
    const button = wrapper.get('[role="button"]')

    expect(wrapper.text()).toContain('AF')
    expect(wrapper.text()).toContain('/min')
    expect(wrapper.text()).toContain('--')
    expect(button.attributes('aria-label')).toBe('Start ademhalingsfrequentie')
    expect(stubs.subscribe).toHaveBeenCalledWith(
      '/topic/vitals',
      expect.any(Function),
    )

    receive(initial)
    await nextTick()

    expect(wrapper.text()).not.toContain('15')
    expect(button.attributes('aria-pressed')).toBe('false')

    await button.trigger('click')

    expect(wrapper.text()).toContain('15')
    expect(button.attributes('aria-pressed')).toBe('true')
    expect(button.attributes('aria-label')).toBe('Stop ademhalingsfrequentie')

    receive({ ...initial, respRate: 22 })
    await nextTick()

    expect(wrapper.text()).toContain('22')

    // Apnea / flatline value (0) should display as 0 rather than --
    receive({ ...initial, respRate: 0 })
    await nextTick()

    expect(button.text()).toBe('0')

    await button.trigger('click')
    expect(button.attributes('aria-pressed')).toBe('false')
    expect(button.text()).toBe('--')

    wrapper.unmount()
  })

  it('toggles via Enter and Space keys', async () => {
    const wrapper = mount(RespirationRateCard)
    const button = wrapper.get('[role="button"]')

    stubs.state.receive!(initial)
    await nextTick()

    await button.trigger('keydown.enter')
    expect(button.attributes('aria-pressed')).toBe('true')
    expect(button.text()).toBe('15')

    await button.trigger('keydown.space')
    expect(button.attributes('aria-pressed')).toBe('false')
    expect(button.text()).toBe('--')

    wrapper.unmount()
  })

  it('rounds fractional ramped respiration rate values to whole numbers', async () => {
    const wrapper = mount(RespirationRateCard)
    const button = wrapper.get('[role="button"]')

    await button.trigger('click')

    stubs.state.receive!({ ...initial, respRate: 15.4 })
    await nextTick()
    expect(button.text()).toBe('15')

    stubs.state.receive!({ ...initial, respRate: 15.6 })
    await nextTick()
    expect(button.text()).toBe('16')

    wrapper.unmount()
  })

  it('keeps the lecturer preview visible and non-interactive', async () => {
    const wrapper = mount(RespirationRateCard, {
      props: { preview: true },
    })

    stubs.state.receive!(initial)
    await nextTick()

    expect(wrapper.text()).toContain('15')
    expect(wrapper.find('[role="button"]').exists()).toBe(false)

    wrapper.unmount()
  })
})
