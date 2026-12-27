import assert from 'node:assert/strict'
import test from 'node:test'
import {
  createSpeechInput,
  isSpeechRecognitionSupported,
  speechErrorMessage,
  unsupportedSpeechMessage
} from '../src/utils/speechInput.js'

class FakeRecognition {
  constructor() {
    FakeRecognition.latest = this
    this.starts = 0
    this.aborts = 0
  }
  start() { this.starts++ }
  abort() { this.aborts++ }
  stop() { this.stops = (this.stops || 0) + 1 }

  result(resultIndex, ...results) {
    this.onresult?.({
      resultIndex,
      results: results.map(([transcript, isFinal = false]) => Object.assign([{ transcript }], { isFinal }))
    })
  }
}

test('detects the standard and prefixed speech APIs and handles missing support', () => {
  assert.equal(isSpeechRecognitionSupported({ SpeechRecognition: FakeRecognition }), true)
  assert.equal(isSpeechRecognitionSupported({ webkitSpeechRecognition: FakeRecognition }), true)
  assert.equal(isSpeechRecognitionSupported({ SpeechRecognition: 'invalid' }), false)
  assert.equal(isSpeechRecognitionSupported({}), false)
  const errors = []
  const missing = createSpeechInput({ onError: error => errors.push(error) }, {})
  assert.equal(missing.start(), false)
  assert.deepEqual(errors, [unsupportedSpeechMessage])
})

test('replaces interim results, uses resultIndex and confirms final segments once', () => {
  const states = []
  const updates = []
  const input = createSpeechInput({
    onState: state => states.push(state),
    onTranscript: result => updates.push(result)
  }, { SpeechRecognition: FakeRecognition, webkitSpeechRecognition: class { constructor() { assert.fail('unexpected prefixed API') } } })
  assert.equal(input.start(), true)
  const recognition = FakeRecognition.latest
  assert.equal(input.start(), false)
  assert.equal(recognition.starts, 1)
  assert.equal(recognition.lang, 'zh-CN')
  assert.equal(recognition.interimResults, true)
  assert.equal(recognition.continuous, true)
  recognition.onstart()
  recognition.result(0, ['川'])
  recognition.result(0, ['川'])
  recognition.result(0, ['川西', true], ['五'])
  recognition.result(1, ['川西', true], ['五天'])
  recognition.result(1, ['川西', true], ['五天', true], ['自驾'])
  recognition.result(2, ['川西', true], ['五天', true])
  recognition.onend()
  assert.deepEqual(states, ['starting', 'listening', 'idle'])
  assert.deepEqual(updates, [
    { text: '川', final: '' },
    { text: '川西五', final: '川西' },
    { text: '川西五天', final: '川西' },
    { text: '川西五天自驾', final: '川西五天' },
    { text: '川西五天', final: '川西五天' }
  ])
  assert.equal(recognition.onresult, null)
})

test('stops safely during startup and ignores results or errors from an earlier session', () => {
  const states = []
  const input = createSpeechInput({
    onState: state => states.push(state),
    onTranscript: () => assert.fail('stale transcript'),
    onError: () => assert.fail('stale error')
  }, { webkitSpeechRecognition: FakeRecognition })
  input.start()
  const previous = FakeRecognition.latest
  const lateResult = previous.onresult
  const lateError = previous.onerror
  previous.abort = () => { throw new Error('not started yet') }

  input.stop()
  input.stop()
  assert.equal(previous.stops, 1)
  input.start()
  const current = FakeRecognition.latest
  previous.onstart()
  assert.equal(previous.stops, 2)
  lateResult({ results: [] })
  lateError({ error: 'network' })
  previous.onend()
  current.onstart()
  input.stop()
  assert.equal(current.aborts, 1)
  assert.deepEqual(states, ['starting', 'idle', 'starting', 'listening', 'idle'])
})

test('maps native errors and returns to idle after startup or runtime failure', () => {
  for (const [code, text] of [
    ['not-allowed', /麦克风权限/],
    ['service-not-allowed', /浏览器限制/],
    ['no-speech', /没有听到声音/],
    ['audio-capture', /设备连接/],
    ['network', /连接中断/],
    ['other', /未能完成/]
  ]) assert.match(speechErrorMessage(code), text)

  const states = []
  const errors = []
  class PermissionDenied extends FakeRecognition {
    start() { throw Object.assign(new Error(), { name: 'NotAllowedError' }) }
  }
  const browser = { SpeechRecognition: PermissionDenied }
  const input = createSpeechInput({ onState: state => states.push(state), onError: message => errors.push(message) }, browser)
  assert.equal(input.start(), false)
  assert.equal(FakeRecognition.latest.aborts, 1)
  browser.SpeechRecognition = FakeRecognition
  assert.equal(input.start(), true)
  FakeRecognition.latest.onerror({ error: 'network' })
  assert.deepEqual(states, ['starting', 'idle', 'starting', 'idle'])
  assert.deepEqual(errors, [speechErrorMessage('not-allowed'), speechErrorMessage('network')])
})
