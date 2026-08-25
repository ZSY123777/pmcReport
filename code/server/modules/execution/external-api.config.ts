export interface ExternalExecutionApiConfig {
  triggerUrl: string;
  statusUrl: string;
}

export const EXTERNAL_EXECUTION_API: ExternalExecutionApiConfig = {
  triggerUrl: '',
  statusUrl: '',
};

export const isExternalExecutionApiConfigured = (): boolean =>
  EXTERNAL_EXECUTION_API.triggerUrl !== '' &&
  EXTERNAL_EXECUTION_API.statusUrl !== '';
