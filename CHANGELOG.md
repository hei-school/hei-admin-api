# [1.188.0](https://github.com/hei-school/hei-admin-api/compare/v1.187.1...v1.188.0) (2026-12-17)


### Bug Fixes

* absences list sorted by event begin_datetime desc ([7ff380b](https://github.com/hei-school/hei-admin-api/commit/7ff380ba709bf132d53252663de0cbbfb71f10b0))
* compute yearly results for every level once a promotion's cycle is over ([47e080b](https://github.com/hei-school/hei-admin-api/commit/47e080bcc52ddaa504bef4d26b2bb7ba28c2ec39))
* default to application/octet-stream when content type is unknown ([66acbbc](https://github.com/hei-school/hei-admin-api/commit/66acbbc79f84243b73559d9d84d3f53de5367a12))
* ignore student with yearly result null ([1593685](https://github.com/hei-school/hei-admin-api/commit/1593685315fc403669b47a1665a1b53f7463f9a9))
* repair migration collision ([1ffebe2](https://github.com/hei-school/hei-admin-api/commit/1ffebe27c84a1b1ac68a42ef055d01a7d5d05479))


### Features

* add lms_tmp_password to whoami ([a40df26](https://github.com/hei-school/hei-admin-api/commit/a40df269fe5a8e81fe77c119dbd7dacd760fd831))
* **db:** create function get_course_attendance_rate by course code and academic year ([ad435de](https://github.com/hei-school/hei-admin-api/commit/ad435de1b1d47e3c49bd5fac36d3683e51dbd99e))
* filter student's document by ref ([0e0de4b](https://github.com/hei-school/hei-admin-api/commit/0e0de4bd702ef4291970457281934c6b214b93aa))
* retry the PSP verification of mobile payments left stale ([55d3db0](https://github.com/hei-school/hei-admin-api/commit/55d3db072aa874985081f41270236c1e65e51636))



## [1.187.1](https://github.com/hei-school/hei-admin-api/compare/v1.187.0...v1.187.1) (2026-11-18)


### Bug Fixes

* students list sorted by entrance_datetime desc with no client-facing param ([9184c5b](https://github.com/hei-school/hei-admin-api/commit/9184c5b73550581355944b9c5d4e742cf318fa48))
* yearly result generation ([02f02c6](https://github.com/hei-school/hei-admin-api/commit/02f02c6e4762ac077e65e2f14b2f8cc0bc7e4b73))



# [1.187.0](https://github.com/hei-school/hei-admin-api/compare/v1.185.0...v1.187.0) (2026-11-06)


### Bug Fixes

* filter student by entry datetime and order desc  ([b594b5d](https://github.com/hei-school/hei-admin-api/commit/b594b5dc21a869995c105295b76bb3f5a3f60b3c))
* promotions page cut short by group join ([d59c8d9](https://github.com/hei-school/hei-admin-api/commit/d59c8d9a4c580a7ec124aea4f71484923ef9a35d))


### Features

* disable unpaid fees of left students ([bddd932](https://github.com/hei-school/hei-admin-api/commit/bddd93216dd00b792a8cccab7f4d14785eabeb06))
* export student result overviews and student yearly result ([ea67326](https://github.com/hei-school/hei-admin-api/commit/ea67326215d6787bbd1475d83e0bc0005dba0559))



# [1.185.0](https://github.com/hei-school/hei-admin-api/compare/v1.184.1...v1.185.0) (2026-10-30)


### Bug Fixes

* badges fixed at 88 x 56 mm, without page margin ([cd36371](https://github.com/hei-school/hei-admin-api/commit/cd3637128bb36316c0f8456d08f5cc91a0aa8eb3))


### Features

* add another status for complaint ([d97c9b8](https://github.com/hei-school/hei-admin-api/commit/d97c9b864c80561d37e8cf387884915f2363e57a))
* reclamation system ([9d097e1](https://github.com/hei-school/hei-admin-api/commit/9d097e11aa280698fa16ac2ee3771a702e8d24ff))



## [1.184.1](https://github.com/hei-school/hei-admin-api/compare/v1.184.0...v1.184.1) (2026-10-16)


### Bug Fixes

* befiana bearer token error ([ffd8209](https://github.com/hei-school/hei-admin-api/commit/ffd8209b05d0cad16911d7d4bd410db2ec17a644))
* befiana number format to e164 and set sendAt mandatory ([f724470](https://github.com/hei-school/hei-admin-api/commit/f724470bc8bfede84352ffa0a7b6420a7a013435))



# [1.184.0](https://github.com/hei-school/hei-admin-api/compare/v1.180.0...v1.184.0) (2026-10-16)


### Bug Fixes

* badge QR code links to /badges/{id} ([dc427c4](https://github.com/hei-school/hei-admin-api/commit/dc427c4896beb7138c2d26fadf4ade0296545b82))
* FailedFeeByMpbsNotification npe block mailling service ([a90bda5](https://github.com/hei-school/hei-admin-api/commit/a90bda5e16cc9a28b216c09454567477ebaf8a9e))
* increase client version ([cbedd6e](https://github.com/hei-school/hei-admin-api/commit/cbedd6e740ba2a5e87b8ee3daaf2274f0a86a024))
* retake exam and student result overview pagination ([7bd8703](https://github.com/hei-school/hei-admin-api/commit/7bd87030fbd4548db0e02bcfdcb62a9a06b8a2eb))
* save badges once their pdf is printed, download photos in parallel, no badge for students who left ([39c027c](https://github.com/hei-school/hei-admin-api/commit/39c027c91e913e9d2b1356a0f908535f9877c5ca))


### Features

* create retake exam fee auto while creating retake exam ([436ce8f](https://github.com/hei-school/hei-admin-api/commit/436ce8fb653774fc6340100fc78e41cd0d550a6b))
* encrypted public badge with late fees, automatic attendance for teachers, no expiration after licence ([8afd902](https://github.com/hei-school/hei-admin-api/commit/8afd9020ae93eb9ffcc689e6c5748fe9ab34dde8))
* export student retake exam per session or course ([f5a3b10](https://github.com/hei-school/hei-admin-api/commit/f5a3b10afd3d101ee66341b3667cde2f52650987))
* migration Sms By Befiana V1 to V2 ([035a2c4](https://github.com/hei-school/hei-admin-api/commit/035a2c4b14df723539e6c8a2194ba6d94b94c19c))
* public badge at /badges, nothing on revoked badges, no expiration from L3 and student situation ([a5091f9](https://github.com/hei-school/hei-admin-api/commit/a5091f9baef179ab27dc2e833b78afa16880c864))



# [1.180.0](https://github.com/hei-school/hei-admin-api/compare/v1.179.0...v1.180.0) (2026-10-07)


### Bug Fixes

* public badge denied behind the lambda function url ([e051b21](https://github.com/hei-school/hei-admin-api/commit/e051b21bc73f2098701f0a66e22d0beef91b6da8))
* update API URLs ([ca27c96](https://github.com/hei-school/hei-admin-api/commit/ca27c9628b8f99b68c79814c11af0804848ed90f))


### Features

* add actual balance in credit transaction ([36433e3](https://github.com/hei-school/hei-admin-api/commit/36433e32e336b1a9e78c7d6c6a1fe6154223125e))
* badges valid for one academic year, level from student promotions ([1d78b5c](https://github.com/hei-school/hei-admin-api/commit/1d78b5ca1adc08b93aa2e7dee5f04e0170731ec1))
* only one badge in circulation per student and academic year ([5aeca71](https://github.com/hei-school/hei-admin-api/commit/5aeca7168441e2215cdefcaaa3e561f9d80d2b46))
* print or remove the badge of one student ([3493564](https://github.com/hei-school/hei-admin-api/commit/3493564ce17c1bc2449214bdda053b0c2e6436a3))



# [1.179.0](https://github.com/hei-school/hei-admin-api/compare/v1.178.0...v1.179.0) (2026-10-01)


### Bug Fixes

* fetch contact's group ([8e85b1c](https://github.com/hei-school/hei-admin-api/commit/8e85b1ce284780409523cb596a8fadf7da53a29e))


### Features

* implementation badge ([0fb9f52](https://github.com/hei-school/hei-admin-api/commit/0fb9f521447af4647d75c2bf33c5887cc9c8e2d6))



# [1.178.0](https://github.com/hei-school/hei-admin-api/compare/v1.177.0...v1.178.0) (2026-10-01)


### Features

* return linked student while getting monitor's contact ([a592dc6](https://github.com/hei-school/hei-admin-api/commit/a592dc6461a46f93117f94d0246a6ca87668aa46))



# [1.177.0](https://github.com/hei-school/hei-admin-api/compare/v1.176.0...v1.177.0) (2026-09-30)


### Bug Fixes

* **documenso:** keep a failed filing from rolling the fiche back ([1faab58](https://github.com/hei-school/hei-admin-api/commit/1faab585a46c620558497e7cc89c2e06fd274c76))
* payment creation by admin ([f3571e2](https://github.com/hei-school/hei-admin-api/commit/f3571e2c386381ba6b3c192ea74c6ea91a852ba1))
* payment duplication ([129eb1f](https://github.com/hei-school/hei-admin-api/commit/129eb1f36f784d093cd3a070b81c2f648b10baf5))


### Features

* create group contact automatically while creating a student group ([82c34dd](https://github.com/hei-school/hei-admin-api/commit/82c34dd4f23dda38d34432f3adfe0afaaecfea9d))



