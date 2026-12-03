export function meetsPasswordPolicy(password: string): boolean {
    const codePoints = Array.from(password);
    return codePoints.length >= 8
        && /\p{L}/u.test(password)
        && /\p{N}/u.test(password)
        && /[^\p{L}\p{N}]/u.test(password);
}
