import type { RpcHandlerManager } from '@/api/rpc/RpcHandlerManager'
import { RPC_METHODS } from '@hapi/protocol/rpcMethods'
import type { ListProviderUsageResponse } from '@hapi/protocol/apiTypes'
import { listProviderUsage, type ProviderUsageRequest } from '../providerUsage'

export function registerProviderUsageHandlers(rpcHandlerManager: RpcHandlerManager): void {
    rpcHandlerManager.registerHandler<ProviderUsageRequest | null, ListProviderUsageResponse>(
        RPC_METHODS.ProviderUsage,
        async (params) => await listProviderUsage(params ?? {})
    )
}
