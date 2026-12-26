import type { Platform, Settings, SetupStep } from '../api'

const ALL: SetupStep[] = [
  'privacy', 'server', 'microphone', 'permissions', 'shortcuts',
  'practiceDictate', 'practiceEdit', 'practiceSelection', 'targets', 'practiceTranslate', 'summary',
]

export const setupSteps = (platform: Platform) => ALL.filter((step) => step !== 'permissions' || platform.needsPastePermission)

export function resumeStep(onboarding: Settings['onboarding'], platform: Platform): SetupStep {
  if (!onboarding.privacyAccepted) return 'privacy'
  return setupSteps(platform).slice(1).find((step) => !onboarding.passed.includes(step)) ?? 'summary'
}

export const nextStep = (step: SetupStep, platform: Platform) => neighbour(step, platform, 1) ?? 'summary'
export const previousStep = (step: SetupStep, platform: Platform) => neighbour(step, platform, -1)

function neighbour(step: SetupStep, platform: Platform, by: 1 | -1): SetupStep | null {
  const steps = setupSteps(platform)
  return steps[steps.indexOf(step) + by] ?? null
}
