import { useState } from 'react'
import {
    CREATABLE_AGENT_FLAVORS,
    getPermissionModesForFlavor,
    getPermissionModeLabel,
    type PermissionMode
} from '@hapi/protocol'
import { Button } from '@/components/ui/button'
import { SettingsChoiceGroup, SettingsPageContent, SettingsSection, SettingsSwitch } from '@/components/settings/SettingsPrimitives'
import { CLAUDE_EFFORT_OPTIONS, MODEL_OPTIONS, type AgentType } from '@/components/NewSession/types'
import { usesNativePermissionSelect } from '@/lib/codexFamilyPermissionAgents'
import {
    DEFAULT_NEW_SESSION_DEFAULTS,
    loadNewSessionDefaults,
    loadNewSessionDefaultsMap,
    resetNewSessionDefaults,
    updateNewSessionDefaults
} from '@/lib/newSessionDefaults'
import { useTranslation } from '@/lib/use-translation'

/**
 * 新建会话默认值（对齐安卓 SettingsPage.NewSessionDefaults）：
 * 按 agent 分开保存模型 / 强度 / 权限档位，只影响之后新建的会话。
 */
export default function SettingsNewSessionPage() {
    const { t } = useTranslation()
    const [agent, setAgent] = useState<AgentType>('claude')
    const [savedMap, setSavedMap] = useState(() => loadNewSessionDefaultsMap())
    const hasExplicit = agent in savedMap
    const current = loadNewSessionDefaults(agent) ?? DEFAULT_NEW_SESSION_DEFAULTS

    const update = (transform: Parameters<typeof updateNewSessionDefaults>[1]) => {
        updateNewSessionDefaults(agent, transform)
        setSavedMap(loadNewSessionDefaultsMap())
    }

    const agentOptions = CREATABLE_AGENT_FLAVORS.map((value) => ({ value, label: value }))
    const modelOptions = MODEL_OPTIONS[agent] ?? [{ value: 'auto', label: t('settings.newSession.followDefault') }]
    const effortOptions = CLAUDE_EFFORT_OPTIONS
    const nativePermission = usesNativePermissionSelect(agent)
    const permissionModes = getPermissionModesForFlavor(agent)
    const permissionOptions = permissionModes.map((mode) => ({
        value: mode,
        label: getPermissionModeLabel(mode)
    }))
    const selectedPermission = permissionModes.includes(current.permissionMode)
        ? current.permissionMode
        : permissionModes.includes('default')
            ? 'default'
            : permissionModes[0]

    return (
        <SettingsPageContent description={t('settings.newSession.description')}>
            <SettingsSection title={t('settings.newSession.agent')}>
                <SettingsChoiceGroup
                    hideLabel
                    label={t('settings.newSession.agent')}
                    value={agent}
                    options={agentOptions}
                    columns={5}
                    onChange={(value) => setAgent(value as AgentType)}
                />
            </SettingsSection>

            {agent === 'claude' ? (
                <SettingsSection title={t('settings.newSession.claudeSection')}>
                    <SettingsChoiceGroup
                        label={t('settings.newSession.model')}
                        value={current.model}
                        options={modelOptions}
                        onChange={(model) => update(() => ({ model }))}
                    />
                    <SettingsChoiceGroup
                        label={t('settings.newSession.effort')}
                        value={current.effort}
                        options={effortOptions}
                        onChange={(effort) => update(() => ({ effort }))}
                    />
                </SettingsSection>
            ) : null}

            <SettingsSection title={t('settings.newSession.permission')}>
                {nativePermission ? (
                    <SettingsChoiceGroup
                        label={t('settings.newSession.permission')}
                        value={selectedPermission}
                        options={permissionOptions}
                        onChange={(mode) => update(() => ({ permissionMode: mode as PermissionMode }))}
                    />
                ) : (
                    <SettingsSwitch
                        label={t('settings.newSession.yolo')}
                        description={t('settings.newSession.yoloDesc')}
                        checked={current.yolo}
                        onChange={(yolo) => update(() => ({ yolo }))}
                    />
                )}
            </SettingsSection>

            <div className="flex items-center justify-between gap-3 px-1">
                <p className="text-xs leading-snug text-[var(--app-hint)]">
                    {t('settings.newSession.scope')}
                </p>
                {hasExplicit ? (
                    <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        onClick={() => {
                            resetNewSessionDefaults(agent)
                            setSavedMap(loadNewSessionDefaultsMap())
                        }}
                    >
                        {t('settings.newSession.reset')}
                    </Button>
                ) : null}
            </div>
        </SettingsPageContent>
    )
}
