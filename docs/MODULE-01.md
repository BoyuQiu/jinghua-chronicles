# 模块01技术设计
## 约束
- 玩家是 Person 中的一个实体，playerId 只是引用，不存在全局上帝权限。
- 模拟逻辑只在 core，UI 只读取/发起命令；存档在独立 SaveStore。
- 所有实体共享递增的 64 位稳定 ID；引用通过 ID，不保存对象指针。
- 时间为 LocalDate。一次推进 1–3660 日，日推进严格顺序：生日、DAILY、周、月、季、年，同一边界先前一级再后一级。
- 宏观人口按地区聚合，重点人物是样本而非全部人口，父级宏观人口等于直接子级人口总和。
- 随机种子控制开局生成；推进目前没有随机行为。未来要增加随机流时必须保存随机状态或由种子、日期、实体ID确定。
- 核心存档保留全部事件，UI仅展示最近100条。后续长周期版本应引入分页/分段存储。

## 数据模型
| 实体 | 持久字段 |
|--|--|
| Region | id, name, kind, parentId, population |
| Organization | id, name, kind, regionId, parentId |
| Position | id, name, organizationId, occupantId |
| Person | id, name, gender, birth, regionId, householdId |
| Household | id, name, regionId |
| Asset | id, name, ownerKind, ownerId, cents |
| Relationship | id, fromId, toId, kind, affinity, trust |
| Event | id, date, kind, subjectId, text |

所有金额使用整数分。好感 -100~100、信任 0~100；关系有方向，不隐含双向对称。身份、行政职级、党内职位、任命授权、政治组织成员资格以及岗位兼任后续单独设计；本模块不将职务当作人物固定属性。

## 存储
JHW1 magic、schema version、payload bytes、CRC32、payload；显式字段顺序、枚举按名称编码、日期用 epochDay，禁止 Java 对象反序列化。每次加载重新验证引用、唯一 ID、层级、人口、取值范围；只支持 schema=1，遇到未来版本明确拒绝，后续升级需编写迁移器。直写临时文件、sync 后原子移动，平台不支持时回退普通移动。

## 扩展方式
SystemModule 可注册到 Engine，按 Phase 接收结算。当前模块注册次序决定调用次序；新模块应通过明确的受控核心命令修改世界，不让 UI 直接写 Map。扩展数据需要同步新增校验、初始化、编码、解码、迁移和回归测试。未来若模块包含随机行为、定时待办、经济流水等，需要完整持久化它们。当前 Engine 的模块注册表为进程内配置，不属于存档数据。
