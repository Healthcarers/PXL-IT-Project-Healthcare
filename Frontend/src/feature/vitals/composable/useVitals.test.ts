// @vitest-environment happy-dom
import { flushPromises, mount } from '@vue/test-utils'
import { defineComponent, h, nextTick, ref } from 'vue'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { provideMonitorRoom } from '../../room/composable/useMonitorRoom'
import { useVitals, type VitalsResponse } from './useVitals'
import api from '../../login/services/refreshService'
import { subscribeTopic } from '../../../websocket/stompClient'

vi.mock('../../login/services/refreshService', () => ({ default: { get: vi.fn() } }))
vi.mock('../../../websocket/stompClient', () => ({ connected: ref(true), subscribeTopic: vi.fn() }))
const first: VitalsResponse = { heartRate: 132.5, spo2: 89, respRate: 26, etco2: 48, ampScale: 1.4, sysIbp: 275, diasIbp: 160, temperature: 36.5 }
const second: VitalsResponse = { ...first, heartRate: 75, sysIbp: 120, diasIbp: 80 }
const listeners = new Map<string, (vitals: VitalsResponse) => void>()
const cleanup = vi.fn()
const wrappers: ReturnType<typeof mount>[] = []
const Consumer = defineComponent({
  setup() {
    const { vitals } = useVitals()
    return () => h('output', JSON.stringify(vitals.value))
  },
})
function monitor(code: string) {
  const wrapper = mount(defineComponent({
    props: { code: { type: String, required: true } },
    setup(props) {
      provideMonitorRoom(() => props.code)
      return () => h(Consumer)
    },
  }), { props: { code } })
  wrappers.push(wrapper)
  return wrapper
}
beforeEach(() => {
  vi.clearAllMocks()
  listeners.clear()
  vi.mocked(subscribeTopic).mockImplementation((topic, handler) => {
    listeners.set(topic, handler)
    return cleanup
  })
})
afterEach(() => {
  wrappers.splice(0).forEach(wrapper => wrapper.unmount())
})

it('keeps all exact scenario values isolated between room monitors', async () => {
  vi.mocked(api.get).mockResolvedValueOnce({ data: first }).mockResolvedValueOnce({ data: second })
  const a = monitor('abc123')
  const b = monitor('DEF456')
  await flushPromises()
  expect(api.get).toHaveBeenCalledWith('/rooms/ABC123/vitals')
  expect(JSON.parse(a.text())).toEqual(first)
  expect(JSON.parse(b.text())).toEqual(second)
  listeners.get('/topic/rooms/ABC123/vitals')!({ ...first, heartRate: 40 })
  await nextTick()
  expect(JSON.parse(a.text()).heartRate).toBe(40)
  expect(JSON.parse(b.text()).heartRate).toBe(75)
})

it('ignores a stale fetch after a live update and cleans subscriptions on room switches', async () => {
  let resolve!: (response: { data: VitalsResponse }) => void
  vi.mocked(api.get).mockImplementationOnce(() => new Promise(done => { resolve = done }))
    .mockResolvedValueOnce({ data: second })
  const wrapper = monitor('ABC123')
  const oldListener = listeners.get('/topic/rooms/ABC123/vitals')!
  oldListener(first)
  resolve({ data: second })
  await flushPromises()
  expect(JSON.parse(wrapper.text())).toEqual(first)
  await wrapper.setProps({ code: 'DEF456' })
  await flushPromises()
  expect(cleanup).toHaveBeenCalledOnce()
  oldListener(first)
  await nextTick()
  expect(JSON.parse(wrapper.text())).toEqual(second)
  wrapper.unmount()
  expect(cleanup).toHaveBeenCalledTimes(2)
})

it('shares one fetch and STOMP subscription across multiple consumers in the same room', async () => {
  vi.mocked(api.get).mockResolvedValueOnce({ data: first })
  const MultiConsumer = defineComponent({
    props: { code: { type: String, required: true } },
    setup(props) {
      provideMonitorRoom(() => props.code)
      return () => h('div', [h(Consumer), h(Consumer), h(Consumer)])
    },
  })
  const wrapper = mount(MultiConsumer, { props: { code: 'RM99' } })
  wrappers.push(wrapper)
  await flushPromises()

  expect(api.get).toHaveBeenCalledTimes(1)
  expect(api.get).toHaveBeenCalledWith('/rooms/RM99/vitals')
  expect(subscribeTopic).toHaveBeenCalledTimes(1)

  listeners.get('/topic/rooms/RM99/vitals')!({ ...first, heartRate: 0 })
  await nextTick()
  const outputs = wrapper.findAll('output')
  expect(outputs).toHaveLength(3)
  outputs.forEach(output => {
    expect(JSON.parse(output.text()).heartRate).toBe(0)
  })

  wrapper.unmount()
  expect(cleanup).toHaveBeenCalledTimes(1)
})
