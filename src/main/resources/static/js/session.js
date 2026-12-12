// Who is signed in, shared by the views that word things differently for the
// admin (who sees everyone's links) and for everyone else.

export const session = { signedIn: false, username: null, admin: false };

export function setSession(s) {
  session.signedIn = Boolean(s && s.signedIn);
  session.username = session.signedIn ? s.username : null;
  session.admin = session.signedIn && Boolean(s.admin);
}

/** The owner's name when it's worth showing: only the admin sees other people's links. */
export function otherOwner(owner) {
  return session.admin && owner && owner !== session.username ? owner : null;
}
