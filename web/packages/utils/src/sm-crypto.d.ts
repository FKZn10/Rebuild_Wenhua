declare module 'sm-crypto' {
  export const sm2: {
    generateKeyPairHex: () => { publicKey: string; privateKey: string };
    doEncrypt: (data: string, publicKey: string, cipherMode?: string | number) => string;
    doDecrypt: (cipherText: string, privateKey: string, cipherMode?: string | number) => string;
    doSign: (data: string, privateKey: string) => string;
    doVerifySignature: (data: string, sign: string, publicKey: string) => boolean;
  };

  export const sm3: (data: string) => string;

  export const sm4: {
    encrypt: (
      data: string,
      key: string,
      inputEncoding?: 'utf8' | 'hex',
      outputEncoding?: 'base64' | 'hex',
      options?: { mode: 'ecb' | 'cbc'; iv?: string }
    ) => string;
    decrypt: (
      data: string,
      key: string,
      inputEncoding?: 'base64' | 'hex',
      outputEncoding?: 'utf8' | 'hex',
      options?: { mode: 'ecb' | 'cbc'; iv?: string }
    ) => string;
  };
}
