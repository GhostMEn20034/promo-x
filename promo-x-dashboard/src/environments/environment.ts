import { Environment } from './environment.model';

/**
 * promo-x-core's base URL, set at build time because the backend host isn't fixed:
 * `yarn build --define "PROMOX_API_URL='https://api.example.com'"`. CI takes it from the PROMOX_API_URL variable.
 */
declare const PROMOX_API_URL: string;

export const environment: Environment = {
  apiUrl: PROMOX_API_URL,
  auth: {
    // Cloud-IAM serves Keycloak under /auth
    url: 'https://lemur-15.cloud-iam.com/auth',
    realm: 'promox',
    clientId: 'promo-x-web',
  },
};
