export interface WebDavFolderItem {
  type: 'folder';
  name: string;
  path: string;
  lastModified?: string;
}

export interface WebDavTrack {
  type: 'track';
  id: string;
  name: string;
  title: string;
  artist: string;
  path: string;
  extension: string;
  mimeType: string;
  sizeBytes: number;
  lastModified?: string;
  streamToken?: string;
}

export type WebDavEntry = WebDavFolderItem | WebDavTrack;

export interface WebDavConnectionInfo {
  sessionId: string;
  serverOrigin: string;
  basePath: string;
  username: string;
}

export interface WebDavConnectPayload {
  serverUrl: string;
  basePath: string;
  username: string;
  password: string;
}
