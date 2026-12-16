export type AuthUser = {
  id: number;
  email: string;
  role: string;
  organizationId: number;
};

export type AuthResponse = {
  accessToken: string;
  tokenType: "Bearer";
  user: AuthUser;
};

export type LoginRequest = {
  email: string;
  password: string;
};
