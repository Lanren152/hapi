import { homedir } from 'node:os'
import { join } from 'node:path'

/** Expand a leading `~` or `~/`/`~\` using the host path separator. */
export function expandHomePath(value: string): string {
    if (value === '~') {
        return homedir()
    }
    if (value.startsWith('~/') || value.startsWith('~\\')) {
        return join(homedir(), value.slice(2))
    }
    return value
}
