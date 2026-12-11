export const passwordRequirements =
    '至少 12 个字符，包含字母和数字或符号，最多 72 个 UTF-8 字节。'

export function validateNewPassword(
    _rule: unknown,
    value: string,
    done: (error?: Error) => void,
) {
    if (
        [...value].length < 12 ||
        new TextEncoder().encode(value).length > 72 ||
        !/\p{L}/u.test(value) ||
        !/[^\p{L}\s]/u.test(value)
    ) {
        done(new Error(passwordRequirements))
        return
    }
    done()
}
