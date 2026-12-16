import net from 'node:net';

export const AUTO_SELECT_FAMILY_ATTEMPT_TIMEOUT_MS = 250;

/**
 * Node 18 disables RFC 8305 Happy Eyeballs by default, so networks with broken IPv6
 * routes stall on AAAA connections until timeout. Enable automatic IPv4 fallback
 * before loading upstream HTTP clients.
 */
export function configureNetworkDefaults(netModule = net) {
  netModule.setDefaultAutoSelectFamily?.(true);
  netModule.setDefaultAutoSelectFamilyAttemptTimeout?.(AUTO_SELECT_FAMILY_ATTEMPT_TIMEOUT_MS);
}
