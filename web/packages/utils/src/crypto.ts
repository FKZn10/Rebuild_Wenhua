import CryptoJS from 'crypto-js';
import { sm2 } from 'sm-crypto';

const SM2_CIPHER_MODE = 1;
const SM2_PUBLIC_KEY =
  '04990bdd813a9cc51be19e04c682b404974207d062e8c83ee736ad653056168d659ad16d72ddb0a5d6a992917f1018bdc641da024aaf27f84ff6897337aa999105';

/** 国密 SM2 加密 */
export function doEncryptM2(param: string) {
  return `04${sm2.doEncrypt(param, SM2_PUBLIC_KEY, SM2_CIPHER_MODE)}`;
}

/** MD5 hash for plain text */
export function md5(text: string) {
  return CryptoJS.MD5(text).toString();
}

export class Crypto<T extends object> {
  /** Secret */
  secret: string;

  constructor(secret: string) {
    this.secret = secret;
  }

  encrypt(data: T): string {
    const dataString = JSON.stringify(data);
    const encrypted = CryptoJS.AES.encrypt(dataString, this.secret);
    return encrypted.toString();
  }

  decrypt(encrypted: string) {
    const decrypted = CryptoJS.AES.decrypt(encrypted, this.secret);
    const dataString = decrypted.toString(CryptoJS.enc.Utf8);
    try {
      return JSON.parse(dataString) as T;
    } catch {
      // avoid parse error
      return null;
    }
  }
}
