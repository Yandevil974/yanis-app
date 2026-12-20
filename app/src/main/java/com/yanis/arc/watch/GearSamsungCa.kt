package com.yanis.arc.watch

import android.util.Base64
import java.io.ByteArrayInputStream
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey

/**
 * Certificats d'autorité intermédiaires officiels Samsung Tizen (v67).
 *
 * Contient l'ensemble complet des CA intermédiaires Samsung (Mobile/Gear + VD 2025)
 * extraits de `tizen-certificate-extension`, et sélectionne mathématiquement par
 * vérification de signature RSA (`leaf.verify(ca.publicKey)`) l'autorité exacte
 * ayant signé le certificat renvoyé par `svdca.samsungqbe.com`.
 */
object GearSamsungCa {

    // 1. Mobile / Gear Author CA (Root = Tizen Developers Root Class)
    const val GEAR_AUTHOR_CA_PEM = """-----BEGIN CERTIFICATE-----
MIIDmzCCAoOgAwIBAgICYygwDQYJKoZIhvcNAQELBQAwXjEaMBgGA1UECgwRVGl6
ZW4gQXNzb2NpYXRpb24xGjAYBgNVBAsMEVRpemVuIEFzc29jaWF0aW9uMSQwIgYD
VQQDDBtUaXplbiBEZXZlbG9wZXJzIFJvb3QgQ2xhc3MwHhcNMTMxMjMwMTUwNTU4
WhcNMjgxMjI2MTUwNTU4WjCBsDELMAkGA1UEBhMCS1IxFDASBgNVBAgMC1NvdXRo
IEtvcmVhMQ4wDAYDVQQHDAVTdXdvbjEmMCQGA1UECgwdU2Ftc3VuZyBFbGVjdHJv
bmljcyBDby4sIEx0ZC4xDzANBgNVBAsMBk1vYmlsZTEgMB4GA1UEAwwXU2Ftc3Vu
ZyBBdXRob3IgQ0EgQ2xhc3MxIDAeBgkqhkiG9w0BCQEWEXRpemVuQHNhbXN1bmcu
Y29tMIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAs+tRBgnKJs8j7BFg
8/UftqbqTCYBV3Jrg1vKYvEuoTfntYz2uT2SO67raiCsZBAYvJnP54ExkdV++UgB
7BDGniWz7bA1pYKak5kNK5jtLQt2DmZX3qgaLjMyoAz+293CxrBQO4h8NaTQGsO/
WLpeQq2Y1ZEnHsq+EUn90H6Vm0HNW+KUayGPYdey+QSWiiv+L++TSuHrw0b16GYn
83emiTnKTCmwpSOZ712Gy9kccl46/K4C8skEDVZjTk9s7r/MN9ZNZsqRbrT/3AYc
rF4ao8ipwlHK91WJBXXaiQICvp/dNfCSDWpTWy7z4XmgP16pSLnfgZlwEwWfiaav
HRNMmwIDAQABoxAwDjAMBgNVHRMEBTADAQH/MA0GCSqGSIb3DQEBCwUAA4IBAQB/
ZlNMTzlIHqC3mFSqptuQDZG96XnYqiWsbYkqGgNhcq6c/B3TQsg7Z8cxXY/eqJQD
N5gbrIpiUugMRdSOpAEcxF3lwd5koOzVLn+3I7x1k6Q4pZdi1fJx+1XjCtrQgPqt
vwM77urNqIA1MSG6HUPxYAKkRKjWPsg346E8S/c1Hq4UVBYEFcDC467uvWtYjxjE
VQTmNUaUcQLU9P6VEL4QW+t7V54IN6IJDr9HoOGSgApxIBDDU46bMUwl+yK0GPvh
rviwfVPkfmys1hn5N+gWectQVpBB1gbfy2KlLCCvW/Kl1VmtYz1kWwTyG8bwcjE0
GLkwKNN5lPod+FmMhuW9
-----END CERTIFICATE-----"""

    // 2. Samsung v3 Author CA 2025 (Root = Tizen Developers Root Class — reconnue aussi sur Tizen 4.0 !)
    const val VD_AUTHOR_CA_PEM = """-----BEGIN CERTIFICATE-----
MIIEfzCCA2egAwIBAgIEaFN6QzANBgkqhkiG9w0BAQ0FADBeMRowGAYDVQQKDBFU
aXplbiBBc3NvY2lhdGlvbjEaMBgGA1UECwwRVGl6ZW4gQXNzb2NpYXRpb24xJDAi
BgNVBAMMG1RpemVuIERldmVsb3BlcnMgUm9vdCBDbGFzczAeFw0yNTA2MTkwNDI2
MzhaFw00MDA2MTkwNDI2MzhaMIGSMQswCQYDVQQGEwJLUjEaMBgGA1UECAwRUmVw
dWJsaWMgb2YgS29yZWExEzARBgNVBAcMClN1d29uIENpdHkxJjAkBgNVBAoMHVNh
bXN1bmcgRWxlY3Ryb25pY3MgQ28uLCBMdGQuMQswCQYDVQQLDAJWRDEdMBsGA1UE
AwwUU2Ftc3VuZyBWRCBBdXRob3IgQ0EwggIiMA0GCSqGSIb3DQEBAQUAA4ICDwAw
ggIKAoICAQCNLJUDeRdCsRgFNc0VW3Jwx1V/H9EcNmuA0RwLqyJyurv0pRyClBSh
iPBBnJP+rt91k9zhqpTp5r/8xUnIWyyuCd7PassOp4po3ZiLv/0yFclSjIpYIOHY
yIHZkamCm6+L5fSmOzXnzwRId/1rb2LKuz9AP3Hk9I0TSYxlSFbz0jkbAxvcGgrZ
A6siohXUwKRxWfhZTpPQsWd9ZtNRQmg6XYouK9h06TxJ8mYHIpvaDwfnxFPtYdAj
ljCAjUr/UdNPKnC13JCWTCDQXK5ZPSbLxQZD5tDbZSw7kjXFGIHts8bQDN2knMqa
l1dzZjpa5pvrRiWeimg59duMMKzs8l96Hap+13ND6+sN+0gvFc4JuzBUoqRaQqW/
WHl7d1+ySC0z2KUhc4bRUK28rT8fWJ0YkDpxjTvxuM6qdaDnraPnJO6Cze1MoD7y
CDcLkWUmMOv8yxD1cpZcWN7ZMlUzKt73TqHce9zxkvo5QB3VsXPC8H5LP32vRB03
XBhqL6yDDejioyEtpgn3WOdkHz6sJqTvoKe8fSoEa+S6SXctsVBI5RMToq9q20rN
jCSVGur56WVc8jkXuc3RSxgFzMx3RVunfy12hQnbFTWPwfPFS+YO/eHC2w6O9nB9
sm7lHsm+PPc5Nrxty7AS/qVvwLPlkgDwPF7U4LT90ycz+wYHC8LIRwIDAQABoxAw
DjAMBgNVHRMEBTADAQH/MA0GCSqGSIb3DQEBDQUAA4IBAQBNSFmmWl9AjcxAyNWQ
BlO8/Wrc70MlB2JpZ55Vuw2e8rQvWmBC5SjNRHmIu57HgMMGuj0oudCjH/fUkIIk
4XC8DMAj82wUMPKHaihDzylEtj4Otti1SNNjdCIvVPJg3FzcqWR/8xxrYrfoAWsS
2eTTFpx2Ogc3n4XevbwfDPQiWZhE88cbuzWcHIBbwRVU4kjEdFXcsuj6hLijMXkd
/BFgtUOhpo+5H3OnLKdl9yjovOP9A4H3/Ip1ptM7QskVNjLdgJ8wSzZvFSVrYL7O
ft82Jy86eKrQ9kDg46qaDbBfUzRs8akbSfImsskYO97EB+GXbtx92EBhBSHFKe/G
AM0p
-----END CERTIFICATE-----"""

    // 3. Mobile / Gear S3 Public Distributor CA (Root = Samsung Tizen DEVELOPER Public Root Class)
    const val GEAR_PUBLIC_DIST_CA_PEM = """-----BEGIN CERTIFICATE-----
MIIDuzCCAqOgAwIBAgICL+cwDQYJKoZIhvcNAQELBQAwgY8xCzAJBgNVBAYTAktS
MRQwEgYDVQQIDAtTb3V0aCBLb3JlYTEOMAwGA1UEBwwFU3V3b24xJjAkBgNVBAoM
HVNhbXN1bmcgRWxlY3Ryb25pY3MgQ28uLCBMdGQuMTIwMAYDVQQDDClTYW1zdW5n
IFRpemVuIERFVkVMT1BFUiBQdWJsaWMgUm9vdCBDbGFzczAeFw0xMzEyMzAxNTAx
NDdaFw0yODEyMjYxNTAxNDdaMIGeMQswCQYDVQQGEwJLUjEUMBIGA1UECAwLU291
dGggS29yZWExDjAMBgNVBAcMBVN1d29uMSYwJAYDVQQKDB1TYW1zdW5nIEVsZWN0
cm9uaWNzIENvLiwgTHRkLjEPMA0GA1UECwwGTW9iaWxlMTAwLgYDVQQDDCdTYW1z
dW5nIFRpemVuIERFVkVMT1BFUiBQdWJsaWMgQ0EgQ2xhc3MwggEiMA0GCSqGSIb3
DQEBAQUAA4IBDwAwggEKAoIBAQCkqW9d0zO5NFOc7u164DKe9Yx+yEgUnsbhnJas
qHaqT71qaMxyCOjyysZi7gGycDcgmLcUtr2wSMTGWPibK8SrJ8bV/J1cy9nTpljM
3s+lbPIVVxZeufhJkU79tXImHLolERd0vui+rj0Xpd9OzlyNTRt0+PWVT1taWcbf
HL7pUD25hMkTc8C3bC+dUoT1/RhCkXgmUvIor3EnnU0rBtAl4qNtg5y17RLT8dyi
cieAHCcW923YC/ngMZxnBjbL2Ht1RBUvrL6K3X5+l0VeF4qC3g7TKm/a/SGjq12Z
D4sc7rglzjSNlTVSGag6/2WkqxE6HheEBWaloYOdauzwydFNAgMBAAGjEDAOMAwG
A1UdEwQFMAMBAf8wDQYJKoZIhvcNAQELBQADggEBAG88wKjKeTbj5I6wMEvRihd+
gWrESJX3bXUSlHWjUfYKcvg3GzM9cdooscqJdYgN8ezQuYiJQRk7BaPHSlPGkchs
PUjvSM6WvIn9IT+VsEuVBrZNbZMSv6lM6wNig3TEh2OxFTW6Bt8mCZB74EP2wb+3
9Fr5aJwWvmkxQjct3/O+GYPQhe0Lu1qpbbMhzafYYybSmO+om02VcTWyJ/vtLUNy
GfN7aHyBm6PFE5piAfpBaO9Az+zWil1HOsnzu1tGGnyV6IzQ/UiIo5P2sD8I5lEO
Xdf9Eicy9y5z2Ci2zrmDcAGWL8o5wOWrCqML2ijximFzyQ/swlMC9xBIX9RCFws=
-----END CERTIFICATE-----"""

    // 4. Mobile / Gear S3 Partner Distributor CA
    const val GEAR_PARTNER_DIST_CA_PEM = """-----BEGIN CERTIFICATE-----
MIIDvTCCAqWgAwIBAgICfoQwDQYJKoZIhvcNAQELBQAwgZAxCzAJBgNVBAYTAktS
MRQwEgYDVQQIDAtTb3V0aCBLb3JlYTEOMAwGA1UEBwwFU3V3b24xJjAkBgNVBAoM
HVNhbXN1bmcgRWxlY3Ryb25pY3MgQ28uLCBMdGQuMTMwMQYDVQQDDCpTYW1zdW5n
IFRpemVuIERFVkVMT1BFUiBQYXJ0bmVyIFJvb3QgQ2xhc3MwHhcNMTMxMjMwMTUw
MTQ3WhcNMjgxMjI2MTUwMTQ3WjCBnzELMAkGA1UEBhMCS1IxFDASBgNVBAgMC1Nv
dXRoIEtvcmVhMQ4wDAYDVQQHDAVTdXdvbjEmMCQGA1UECgwdU2Ftc3VuZyBFbGVj
dHJvbmljcyBDby4sIEx0ZC4xDzANBgNVBAsMBk1vYmlsZTExMC8GA1UEAwwoU2Ft
c3VuZyBUaXplbiBERVZFTE9QRVIgUGFydG5lciBDQSBDbGFzczCCASIwDQYJKoZI
hvcNAQEBBQADggEPADCCAQoCggEBANZ4SYoV1OV+TbLkMqyp3cbLmtsxzGNBI5Vp
9YllLBIqVeQH3652YXZOoFE5StKV4VTFFPZ81KpUoN55Yey1d/XOizkoMV30SIgA
ycCjsiVQ1nldQtcW+LvwItguMCkdIthSuZ75wmtZsc3Z4dwdWTEFMlS6nYGX8oMj
0clj8c4DAv6eZJBn3R7tY4bRL1Lj6umCDgOQMlRKlCnQLzfZJIY3UJY8Z8EC7VWu
2MR+ZeQwtTRgiYr9Cs43R6MPV4UGuqqsrYpErvetm6q4R+ZLfRG9/sMs0A2vpAZw
6mkRCP2hG8JM4HFwkGJV3pjP/bEwp0VQHx+t+myXk3q7hkcZRU8CAwEAAaMQMA4w
DAYDVR0TBAUwAwEB/zANBgkqhkiG9w0BAQsFAAOCAQEAdEUQlqiFPLGxbHCv2eiF
4gZgVo5cjHSuLuK2BNXjlBD639OroB+xb3AH5Na592rhiZaQ5MFuWZAN61NfI0CV
ic+sNxX92suKTAMFU9XsHSveirx5Z8ettJMaJHzLI71E1CFdDJBzBChnrJ+BBeW3
QTenRlSYUs5kXWjhJWQGfQwlNAmnft/JdBVDY/V+oumtT19VCj04fACl0zRuybvS
XNzO3tP1aPzbtpfnUye5tYzuzP5qYadtVjJU4pnUVVo25iD+qOQG4DTHxMYS+3MW
ACK+EaXMpIOJxQguK/jeMJXGxoKlebVgYuUEKFwtgbJ5hy/ss5epcfyrRjurvAY/
VA==
-----END CERTIFICATE-----"""

    // 5. Gear 2 Legacy Public Distributor CA
    const val GEAR2_PUBLIC_DIST_CA_PEM = """-----BEGIN CERTIFICATE-----
MIIECDCCAvCgAwIBAgICMp0wDQYJKoZIhvcNAQELBQAwgb4xCzAJBgNVBAYTAktS
MRQwEgYDVQQIDAtTb3V0aCBLb3JlYTEOMAwGA1UEBwwFU3V3b24xJjAkBgNVBAoM
HVNhbXN1bmcgRWxlY3Ryb25pY3MgQ28uLCBMdGQuMQ8wDQYDVQQLDAZNb2JpbGUx
KjAoBgNVBAMMIUdFQVIyIERFVkVMT1BFUiBQdWJsaWMgUm9vdCBDbGFzczEkMCIG
CSqGSIb3DQEJARYVZ2VhcjIuc2VjQHNhbXN1bmcuY29tMB4XDTEzMTIzMDE1MDA0
MVoXDTI4MTIyNjE1MDA0MVowgbwxCzAJBgNVBAYTAktSMRQwEgYDVQQIDAtTb3V0
aCBLb3JlYTEOMAwGA1UEBwwFU3V3b24xJjAkBgNVBAoMHVNhbXN1bmcgRWxlY3Ry
b25pY3MgQ28uLCBMdGQuMQ8wDQYDVQQLDAZNb2JpbGUxKDAmBgNVBAMMH0dFQVIy
IERFVkVMT1BFUiBQdWJsaWMgQ0EgQ2xhc3MxJDAiBgkqhkiG9w0BCQEWFWdlYXIy
LnNlY0BzYW1zdW5nLmNvbTCCASIwDQYJKoZIhvcNAQEBBQADggEPADCCAQoCggEB
AJ/RgN3VyfWdM1j/2/suXWPbTxs5WHvz08VSTf1FjE3tJsBr1EtcdGbDQtp6GM63
RCePxB6ckwr+jFcEwWHcOLqm1ywCysbRLhDSsaj4nWDhwuF1kFmwBC9l7lktPATw
iHIYpCxgrDez61NLn8gMspJr2fNraTKgNik0yw2COQ3VTlLqUm8dm2nIGM+HJZcK
2O/SGEzyEb9ohHF4JoU3oTXk2y1070b2U+Nb0b3IzJSYzJlPdHW+buUVKjEBtnDk
ggWuq1oh2iXzsKaHqllCQOtslsj8P9WuC9AxiwXfOKVLmhoC/J0FL9mfgu+t0zJD
cw8e6Zlh/AJ+WL9B2LZKAdcCAwEAAaMQMA4wDAYDVR0TBAUwAwEB/zANBgkqhkiG
9w0BAQsFAAOCAQEAQUoY44hWVte38HvKTfHM/UDpvgmlPXRI/67k/lTvf2e5wD8N
JtpbOLQyqtZ63MMOx2D2lCOji1Y6qUvpW9aBjeQkPsfVUmkx7rWSCCGXz81e55ul
Br/BgHgvY8fT6dvOUPRY8cy3FW3w3oZsathd7rVlb8zVyA4VXoc321lTrz5ghOmM
BUq/IkoPJHsZBm8jry1e5KblrVs67tdThAfgARuh3d+DftrWH79RibKaeM3vu6Fg
obRzCMK2O6SM8umCbCAzeq2WQAPuo8i0irAc5mI8EU7D/L4qWC/l3b4t5YVnXr2G
Pjm1EDjXeJw1Tdo0NPZ6fM3CA62AZ85pCVsrUA==
-----END CERTIFICATE-----"""

    // 6. VD Public Distributor CA 2025
    const val VD_PUBLIC_DIST_CA_PEM = """-----BEGIN CERTIFICATE-----
MIIEvDCCA6SgAwIBAgIQEFcJZvLWjnZy2s9RsDWhmTANBgkqhkiG9w0BAQ0FADCB
kTELMAkGA1UEBhMCS1IxFDASBgNVBAgMC1NvdXRoIEtvcmVhMQ4wDAYDVQQHDAVT
dXdvbjEmMCQGA1UECgwdU2Ftc3VuZyBFbGVjdHJvbmljcyBDby4sIEx0ZC4xCzAJ
BgNVBAsMAlZEMScwJQYDVQQDDB5WRCBERVZFTE9QRVIgUHVibGljIFJvb3QgQ2xh
c3MwHhcNMjUwNjE3MTAyMDEyWhcNMjkwNjE2MjEwMDAwWjCBjzELMAkGA1UEBhMC
S1IxFDASBgNVBAgMC1NvdXRoIEtvcmVhMQ4wDAYDVQQHDAVTdXdvbjEmMCQGA1UE
CgwdU2Ftc3VuZyBFbGVjdHJvbmljcyBDby4sIEx0ZC4xCzAJBgNVBAsMAlZEMSUw
IwYDVQQDDBxWRCBERVZFTE9QRVIgUHVibGljIENBIENsYXNzMIICIjANBgkqhkiG
9w0BAQEFAAOCAg8AMIICCgKCAgEAymA8xOpycAu11WBrw4n2+mIdXfA9jzgEI3wY
dn7o2o4H5o22jihR8aEpsrhW+GTgi+90GxUGwO+o/Nwp5IFp2alNyunF251uVmsj
1WtHBdWy31ex811H6dR0EfJeK5Ksb0XoOLbQP0+K6UM6ojXpYk1Q0aWBoIYDImgu
4zsB75Q30KGVlYqvvUtr0KVNao9LhPLWda3hqe2qwFZSwd1d9N+hHO6xPrtnjO2c
x63kPeWJ3GLmO/0phb+UdMQcGJ2KBpApb/WhN+uDjucvAOwbMFOU3NymS7BWZzS6
/Rca8WEJkY0XBGndUaniYiqOUisQ5aP8I5HIP9EoM/wtk/ldy1CVckX1DyI1o/ZU
QWPXzPsb0/cmKOB1N33CFvejvsrJDipIMUW8TgB5qw/WHbiOlyxPDc+G8LjJ2ww1
wFw9dGVIYpAslcXGyk7r0gHW939mJhUIwP9xZYwGdPKSgjHgjAZrWWrE4D1KqEay
HVLRhLdhYisHPuqmtuEdbXg32yxCeONdSEz0Z7I2CYn9RKIwBzkuWGjwtCyrvocp
0AKANve64h0AV1ttlt4hwLbbnLrFtlF1RMFv6mcnz8pg6sLHLcKoqVJ50X9ZvMCC
j22rlO0FUZ36M1CiV9HJIxH/WoPjftHHuwF+CuJv2kNZuwjTB8dtYpg5PK2sEimB
4oJomS8CAwEAAaMQMA4wDAYDVR0TBAUwAwEB/zANBgkqhkiG9w0BAQ0FAAOCAQEA
DtwJOvOAbqqgiLzR9cD6HQ2Fofjcoyj69XjduhL5syzx82ASu2GeZDYOApG9Uwmb
1w1hXl/UHUFHp0Ob/6SV2wXJTZbBMQlOaYEYwB1crToTfSMTJ5t6LuR+mRQvdBHL
FM94fRQjQz3ZZOtMsq2WvcWN7ZEUDK1KMh+RP5e7z1GlHCJ00lGqNMrqVf0AMRm3
iYfT+46/+CL3IY3iWbn2g3e8mPr0U4ZBpAdWawfHRX21oTCU3b5rJ/s1G7dcvkqk
vu74HrY4f0dpiRCctgdcVuQnWOPFIlLJEkYOiQV1c5Ro/cWUMCo0oR4icvHXb4dP
Fy+35NUwLfcmza3lFdLgrQ==
-----END CERTIFICATE-----"""

    private val ALL_AUTHOR_CAS_PEM = listOf(
        GEAR_AUTHOR_CA_PEM,
        VD_AUTHOR_CA_PEM
    )

    private val ALL_DIST_CAS_PEM = listOf(
        GEAR_PUBLIC_DIST_CA_PEM,
        GEAR_PARTNER_DIST_CA_PEM,
        GEAR2_PUBLIC_DIST_CA_PEM,
        VD_PUBLIC_DIST_CA_PEM
    )

    fun resolveAuthorCaForLeaf(leaf: X509Certificate): X509Certificate {
        val candidates = (ALL_AUTHOR_CAS_PEM + ALL_DIST_CAS_PEM)
            .flatMap { parseX509FromPemOrXml(it) }
        for (ca in candidates) {
            if (isIssuedBy(leaf, ca)) return ca
        }
        return parseX509FromPemOrXml(GEAR_AUTHOR_CA_PEM).first()
    }

    fun resolveDistCaForLeaf(leaf: X509Certificate): X509Certificate {
        val candidates = (ALL_DIST_CAS_PEM + ALL_AUTHOR_CAS_PEM)
            .flatMap { parseX509FromPemOrXml(it) }
        for (ca in candidates) {
            if (isIssuedBy(leaf, ca)) return ca
        }
        return parseX509FromPemOrXml(GEAR_PUBLIC_DIST_CA_PEM).first()
    }

    fun isIssuedBy(child: X509Certificate, issuerCa: X509Certificate): Boolean =
        runCatching {
            child.verify(issuerCa.publicKey)
            true
        }.getOrDefault(false)

    fun matchesPrivateKey(cert: X509Certificate, priv: PrivateKey): Boolean =
        runCatching {
            val pubRsa = cert.publicKey as? RSAPublicKey ?: return false
            val privRsa = priv as? RSAPrivateKey ?: return false
            pubRsa.modulus == privRsa.modulus
        }.getOrDefault(false)

    fun isGearCompatibleDistCa(ca: X509Certificate): Boolean {
        val subj = ca.subjectX500Principal.name
        return !subj.contains("OU=VD")
    }

    fun parseX509FromPemOrXml(text: String): List<X509Certificate> {
        val cf = CertificateFactory.getInstance("X.509")
        val out = ArrayList<X509Certificate>()

        val pemRegex = Regex(
            "-----BEGIN CERTIFICATE-----([\\s\\S]*?)-----END CERTIFICATE-----"
        )
        for (m in pemRegex.findAll(text)) {
            val clean = m.groupValues[1].replace(Regex("\\s+"), "")
            runCatching {
                val der = Base64.decode(clean, Base64.DEFAULT)
                val cert = cf.generateCertificate(ByteArrayInputStream(der)) as X509Certificate
                out.add(cert)
            }
        }
        if (out.isNotEmpty()) return out

        val xmlRegex = Regex("<X509Certificate>([\\s\\S]*?)</X509Certificate>")
        for (m in xmlRegex.findAll(text)) {
            val clean = m.groupValues[1].replace(Regex("\\s+"), "")
            runCatching {
                val der = Base64.decode(clean, Base64.DEFAULT)
                val cert = cf.generateCertificate(ByteArrayInputStream(der)) as X509Certificate
                out.add(cert)
            }
        }
        return out
    }
}
