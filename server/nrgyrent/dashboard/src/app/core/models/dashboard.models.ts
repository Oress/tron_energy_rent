export interface AdminProfile {
  telegramId: number;
  username: string | null;
  firstName: string | null;
  sessionExpiresAt: string;
}

export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface FilterOption {
  value: string;
  displayName: string;
  firstName: string | null;
  balanceType: 'INDIVIDUAL' | 'GROUP';
}

export interface ProviderLiquidity {
  key: string;
  label: string;
  balanceSun: number;
  low: boolean;
  updatedAt: string | null;
}

export interface OverviewResponse {
  ordersProfitSun: number;
  amlProfitSun: number;
  totalProfitSun: number;
  netLiquiditySun: number;
  providerFeeSun: number;
  refPayoutsSun: number;
  refProfitRemainderSun: number;
  depositsPeriodSun: number;
  depositsAllTimeSun: number;
  userBalancesTotalSun: number;
  pendingRefPayoutsSun: number;
  lowLiquidityThresholdSun: number;
  providers: ProviderLiquidity[];
}

export interface OrderItem {
  id: number;
  createdAt: string;
  username: string | null;
  firstName: string | null;
  balanceType: 'INDIVIDUAL' | 'GROUP';
  balanceLabel: string | null;
  txAmount: number | null;
  energyAmount: number | null;
  energyProvider: string | null;
  tariffLabel: string | null;
  sunAmount: number;
  refCommissionSun: number;
  refProfitRemainderSun: number;
  profitSun: number;
  providerFeeSun: number;
  orderStatus: string;
  receiveAddress: string | null;
  serial: string | null;
  txId: string | null;
  correlationId: string | null;
  messageToUpdate: number | null;
  activationFeeSun: number;
  autodelegateSessionId: number | null;
  depositAddress: string | null;
}

export interface OrdersCounts {
  all: number;
  refunded: number;
  activeAutoDelegation: number;
}

export interface OrdersPageResponse {
  page: PageResponse<OrderItem>;
  counts: OrdersCounts;
}

export interface AutoDelegationSession {
  id: number;
  userDisplay: string;
  username: string | null;
  firstName: string | null;
  address: string;
  energyProvider: string | null;
  status: string | null;
  createdAt: string;
}

export interface DepositItem {
  id: number;
  createdAt: string | null;
  balanceType: 'INDIVIDUAL' | 'GROUP';
  balanceLabel: string | null;
  username: string | null;
  firstName: string | null;
  activationFeeSun: number;
  status: string | null;
  depositType: string | null;
  amountSun: number;
  originalAmountSun: number | null;
  exchangeProvider: string | null;
  exchangeOrderId: string | null;
  exchangeSendAmountSun: number | null;
  usdtToTrxRate: number | null;
  walletTo: string;
  walletFrom: string;
  exchangeDepositAddress: string | null;
  exchangePayoutAddress: string | null;
  txId: string;
  exchangeUsdtTx: string | null;
  exchangeTrxTx: string | null;
  retryable: boolean;
  retryBlockedReason: string | null;
}

export interface DepositRetryProviderOption {
  id: string;
  label: string;
  configured: boolean;
  unavailableReason: string | null;
}

export interface DepositRetryOptionsResponse {
  defaultProvider: string | null;
  providers: DepositRetryProviderOption[];
}

export interface RetryDepositResponse {
  deposit: DepositItem | null;
  previousProvider: string | null;
  previousStatus: string | null;
  targetProvider: string;
  message: string;
}

export interface WithdrawalItem {
  id: number;
  createdAt: string;
  username: string | null;
  firstName: string | null;
  balanceType: 'INDIVIDUAL' | 'GROUP';
  balanceLabel: string | null;
  sunAmount: number;
  feeSunAmount: number;
  status: string;
  receiveAddress: string | null;
  txId: string | null;
}

export interface ManualAdjustmentItem {
  id: number;
  balanceType: 'INDIVIDUAL' | 'GROUP';
  loginOrGroup: string;
  amountFromSun: number;
  amountToSun: number;
  deltaSun: number;
  changedByUsername: string | null;
  createdAt: string;
}

export interface CashflowCounts {
  deposits: number;
  withdrawals: number;
  manualAdjustments: number;
}

export type SortDirection = 'asc' | 'desc';

export type UserProfitSortField =
  | 'profit'
  | 'joinedAt'
  | 'referrer'
  | 'login'
  | 'groupName'
  | 'loginOrGroup'
  | 'name'
  | 'balanceType'
  | 'tariff'
  | 'availableBalance'
  | 'income'
  | 'providerFee'
  | 'refCommission'
  | 'manualChanges';

export interface UserProfitItem {
  balanceId: number;
  joinedAt: string | null;
  balanceType: 'INDIVIDUAL' | 'GROUP';
  loginOrGroup: string;
  username: string | null;
  firstName: string | null;
  profitSun: number;
  availableBalanceSun: number;
  incomeSun: number;
  providerFeeSun: number;
  refCommissionSun: number;
  manualChangesSun: number;
  referrerUsername: string | null;
  tariffLabel: string | null;
}

export interface ReferralChild {
  balanceId: number;
  userId: number | null;
  label: string;
}

export interface ReferralTreeNode {
  referrerId: number;
  referrerUsername: string | null;
  referrerFirstName: string | null;
  programLabel: string;
  pendingCommissionSun: number;
  paidPeriodSun: number;
  paidAllSun: number;
  referrals: ReferralChild[];
}

export interface ReferralPayoutItem {
  id: number;
  username: string | null;
  firstName: string | null;
  amountSun: number;
  createdAt: string;
}

export interface UserWithoutReferral {
  telegramId: number;
  username: string | null;
  firstName: string | null;
  balanceId: number | null;
  groupBalanceId: number | null;
}

export interface UsersCounts {
  balances: number;
  referrers: number;
  referralsTotal: number;
  payouts: number;
  withoutReferral: number;
}

export interface AmlCheckItem {
  id: number;
  createdAt: string;
  username: string | null;
  firstName: string | null;
  balanceType: 'INDIVIDUAL' | 'GROUP';
  balanceLabel: string | null;
  provider: string | null;
  tariffLabel: string | null;
  walletAddress: string | null;
  paidSun: number;
  profitSun: number;
  feeSun: number;
  status: string | null;
  paymentStatus: string | null;
  clientOrderId: string | null;
  riskScore: number | null;
  riskLevel: string | null;
  sanctioned: boolean | null;
}

export interface AmlChecksResponse {
  page: PageResponse<AmlCheckItem>;
  periodProfitSun: number;
  totalChecks: number;
  activeAutoAmlCount: number;
}

export interface AutoAmlSession {
  sessionId: number;
  watchedAddress: string;
  thresholdUsdt: number;
  userTelegramId: number;
  username: string | null;
  firstName: string | null;
  amlProvider: string | null;
  balanceTrx: number;
  sessionCreatedAt: string;
  amlChecksLast24h: number;
  lastAmlCheckAt: string | null;
}

export type PeriodPreset =
  | 'today'
  | 'yesterday'
  | '7d'
  | '30d'
  | 'this_month'
  | 'last_month'
  | 'all'
  | 'custom';
export type BalanceTypeFilter = '' | 'INDIVIDUAL' | 'GROUP';
export type ProviderFilter = '' | 'NETTS' | 'ITRX' | 'TRXX' | 'CATFEE';

export interface GlobalFilterCriteria {
  preset: PeriodPreset;
  fromLocal: string; // yyyy-MM-ddTHH:mm in user's local timezone
  toLocal: string;
  loginsOrGroups: string[];
  firstName: string;
  balanceType: BalanceTypeFilter;
  provider: ProviderFilter;
}
